/*
 * Reference runner: AROS speechcore, built for the host, writing what the
 * Kotlin port is diffed against. See tools/make-golden.sh.
 *
 *   oracle translate <speech.iff> <output_size>      lines on stdin
 *   oracle synth     <speech.iff> <rate> <pitch> <mode> <sex> <freq> <mouths>
 *   oracle stages    <speech.iff> <rate> <pitch> <mode> <sex> <freq> <mouths>
 *   oracle say       <speech.iff> <rate> <pitch> <mode> <sex> <freq> <mouths>
 *
 * say translates stdin and writes the raw 8-bit signed PCM to stdout.
 *
 * Input lines are raw bytes; output fields are tab-separated and escaped by
 * Put(): \t \n \\ and \xHH for anything outside printable ASCII.
 */
#include "speechcore.h"
#include "speech_data.h"
#include "synth_internal.h"

#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

static uint32_t crc_table[256];

static void CrcInit(void)
{
    for (uint32_t n = 0; n < 256; ++n)
    {
        uint32_t c = n;
        for (int k = 0; k < 8; ++k)
            c = c & 1 ? 0xedb88320U ^ (c >> 1) : c >> 1;
        crc_table[n] = c;
    }
}

static uint32_t CrcAdd(uint32_t crc, const void *data, size_t length)
{
    const uint8_t *p = data;
    crc = ~crc;
    while (length--)
        crc = crc_table[(crc ^ *p++) & 0xff] ^ (crc >> 8);
    return ~crc;
}

static void Put(const uint8_t *s, size_t n)
{
    for (size_t i = 0; i < n; ++i)
    {
        uint8_t c = s[i];
        if (c == '\t') fputs("\\t", stdout);
        else if (c == '\n') fputs("\\n", stdout);
        else if (c == '\\') fputs("\\\\", stdout);
        else if (c < 0x20 || c > 0x7e) printf("\\x%02x", c);
        else putchar(c);
    }
}

static uint8_t *ReadFile(const char *path, size_t *length)
{
    FILE *f = fopen(path, "rb");
    uint8_t *bytes;
    if (f == NULL) { perror(path); exit(2); }
    fseek(f, 0, SEEK_END);
    *length = (size_t)ftell(f);
    fseek(f, 0, SEEK_SET);
    bytes = malloc(*length);
    if (fread(bytes, 1, *length, f) != *length) { perror(path); exit(2); }
    fclose(f);
    return bytes;
}

static struct SCResource resource;

static void Load(const char *path)
{
    size_t length;
    uint8_t *bytes = ReadFile(path, &length);
    void *workspace = malloc(SCResourceWorkspaceSize(length));
    int rc = SCResourceDecode(bytes, length, workspace,
                              SCResourceWorkspaceSize(length), &resource);
    if (rc != SC_OK || resource.translator == NULL || resource.voice == NULL)
    {
        fprintf(stderr, "%s: resource rc=%d\n", path, rc);
        exit(2);
    }
}

/* Next line from stdin without its newline, or -1 at EOF. */
static long Line(uint8_t **line, size_t *cap)
{
    ssize_t n = getline((char **)line, cap, stdin);
    if (n < 0) return -1;
    if (n > 0 && (*line)[n - 1] == '\n') --n;
    return n;
}

static int Translate(size_t size)
{
    uint8_t *line = NULL;
    size_t cap = 0;
    long n;
    char *out = malloc(size);
    while ((n = Line(&line, &cap)) >= 0)
    {
        long rc;
        memset(out, 0x55, size);
        rc = SCTranslateWith(resource.translator, (const char *)line,
                             (size_t)n, out, size);
        printf("%zu\t", size);
        Put(line, (size_t)n);
        printf("\t%ld\t", rc);
        Put((const uint8_t *)out, strnlen(out, size));
        putchar('\n');
    }
    return 0;
}

struct Capture
{
    uint32_t pcm_crc, mouth_crc;
    size_t samples, mouths, blocks;
    unsigned period, volume;
};

static int CapturePcm(void *context, const int8_t *samples, size_t count,
                      uint16_t period, uint16_t volume)
{
    struct Capture *c = context;
    c->pcm_crc = CrcAdd(c->pcm_crc, samples, count);
    c->samples += count;
    c->blocks += 1;
    c->period = period;
    c->volume = volume;
    return 0;
}

static int CaptureMouth(void *context, const uint8_t *shapes, size_t count)
{
    struct Capture *c = context;
    c->mouth_crc = CrcAdd(c->mouth_crc, shapes, count);
    c->mouths += count;
    return 0;
}

static void *Allocate(void *context, size_t bytes)
{
    (void)context;
    /* Dirty on purpose: the device must not depend on fresh memory. */
    uint8_t *p = malloc(bytes);
    if (p != NULL) memset(p, 0xa5, bytes);
    return p;
}

static void Release(void *context, void *memory)
{
    (void)context;
    free(memory);
}

static void Params(char **argv, struct SCNarratorParams *p)
{
    SCDefaultParams(p);
    p->rate = (uint16_t)atoi(argv[0]);
    p->pitch = (uint16_t)atoi(argv[1]);
    p->mode = (uint16_t)atoi(argv[2]);
    p->sex = (uint16_t)atoi(argv[3]);
    p->sample_frequency = (uint16_t)atoi(argv[4]);
    p->mouths = (uint8_t)atoi(argv[5]);
}

static int Synth(const struct SCNarratorParams *params)
{
    uint8_t *line = NULL;
    size_t cap = 0;
    long n;
    while ((n = Line(&line, &cap)) >= 0)
    {
        struct Capture c = { 0 };
        struct SCSink sink = { CapturePcm, CaptureMouth, NULL, &c,
                               Allocate, Release };
        size_t error = 0;
        int rc = SCSynthWith(resource.voice, line, (size_t)n, params, &sink,
                             &error);
        Put(line, (size_t)n);
        printf("\t%d\t%zu\t%zu\t%u\t%08x\t%zu\t%08x\n", rc, error, c.samples,
               c.period, c.pcm_crc, c.mouths, c.mouth_crc);
    }
    return 0;
}

static int WritePcm(void *context, const int8_t *samples, size_t count,
                    uint16_t period, uint16_t volume)
{
    (void)context;
    (void)period;
    (void)volume;
    return fwrite(samples, 1, count, stdout) == count ? 0 : -1;
}

static int Say(const struct SCNarratorParams *params)
{
    static uint8_t text[65536];
    size_t length = fread(text, 1, sizeof(text), stdin);
    size_t size = length * 8 + 32, error = 0;
    char *phonemes = malloc(size);
    struct SCSink sink = { WritePcm, NULL, NULL, NULL, Allocate, Release };
    long translated = SCTranslateWith(resource.translator, (const char *)text,
                                      length, phonemes, size);
    int rc;
    if (translated != 0)
    {
        fprintf(stderr, "translate: %ld\n", translated);
        return 1;
    }
    rc = SCSynthWith(resource.voice, (const uint8_t *)phonemes,
                     strlen(phonemes), params, &sink, &error);
    fprintf(stderr, "%s\nsynth: %d at %zu\n", phonemes, rc, error);
    return rc != SC_OK;
}

static uint32_t StateCrc(const struct SCPhonemes *s)
{
    uint32_t crc = CrcAdd(0, s->phonemes, sizeof(s->phonemes));
    crc = CrcAdd(crc, s->stress, sizeof(s->stress));
    crc = CrcAdd(crc, s->flags, sizeof(s->flags));
    return crc;
}

static uint32_t ProsodyCrc(const struct SCProsody *q)
{
    uint16_t counters[11] = { q->at_phoneme, q->at_stress, q->at_flag,
        q->arr_at, q->pass, q->stresses, q->syllables, q->first,
        q->boundaries, q->last, q->total };
    return CrcAdd(CrcAdd(0, q->arr, sizeof(q->arr)), counters,
                  sizeof(counters));
}

/* SynthSentence from synth.c, one line per stage. Kept in step with it. */
static size_t Stages(const struct SCVoiceData *voice, const uint8_t *input,
                     size_t length, const struct SCNarratorParams *params)
{
    static struct SCPhonemes state;
    static struct SCProsody prosody;
    struct SCPhonemes *s = &state;
    size_t error = 0, total = 0, bytes;
    uint8_t *storage, *mouths = NULL;
    int rc;

    memset(&prosody, 0xa5, sizeof(prosody));
    rc = SCParsePhonemes(s, voice, input, length, &error);
    printf("\tparse=%d,%zu,%zu,%u,%08x", rc, error, s->consumed, s->count,
           StateCrc(s));
    if (rc != SC_OK || s->count == 0)
        return rc != SC_OK ? 0 : s->consumed;
    SCMarkOnsets(s, voice->attrs);
    printf("\tonsets=%08x", StateCrc(s));
    rc = SCRewritePhonemes(s, voice->allophone_rules,
                           voice->allophone_rule_count, voice->rule_tests,
                           voice->attrs);
    printf("\tallophones=%d,%u,%08x", rc, s->count, StateCrc(s));
    if (rc != SC_OK) return 0;
    rc = SCSpreadStress(s, voice->attrs);
    printf("\tstress=%d,%08x", rc, StateCrc(s));
    if (rc != SC_OK) return 0;
    rc = SCBuildProsody(s, voice->attrs, &prosody, (uint8_t)params->mode);
    printf("\tprosody=%d,%08x,%08x", rc, StateCrc(s), ProsodyCrc(&prosody));
    if (rc != SC_OK) return 0;
    SCAssignDurations(s, voice);
    printf("\tdurations=%08x", StateCrc(s));
    rc = SCRewritePhonemes(s, voice->frame_rules, voice->frame_rule_count,
                           voice->rule_tests, voice->attrs);
    printf("\tframerules=%d,%u,%08x", rc, s->count, StateCrc(s));
    if (rc != SC_OK) return 0;
    bytes = SCFrameStorageSize(s, voice, params->mouths, &total);
    printf("\tstorage=%zu,%zu,%08x", bytes, total, StateCrc(s));
    if (bytes == 0) return 0;
    for (uint16_t i = 0; i < s->count && s->flags[i] != SC_TERMINATOR; ++i)
        if (s->phonemes[i] != 0 && (s->flags[i] & 0x3f) == 0)
        {
            printf("\tbadphoneme");
            return 0;
        }
    storage = calloc(1, bytes);
    if (params->mouths)
        mouths = storage + (total + 1) * 8;
    rc = SCBuildFrames(s, voice, params->sex != 0, storage, mouths, total);
    printf("\tframes=%d,%08x", rc, CrcAdd(0, storage, bytes));
    if (!rc) { free(storage); return 0; }
    SCApplyContourWithAttrs(s, voice->attrs, &prosody, storage, total * 8,
                            params->pitch, (uint8_t)params->mode);
    printf("\tcontour=%08x,%08x", StateCrc(s), CrcAdd(0, storage, bytes));
    SCFinishFrames(s, voice, storage, mouths, total);
    printf("\tfinish=%08x", CrcAdd(0, storage, bytes));
    free(storage);
    return s->consumed;
}

static int StagesMain(const struct SCNarratorParams *params)
{
    uint8_t *line = NULL;
    size_t cap = 0;
    long n;
    while ((n = Line(&line, &cap)) >= 0)
    {
        size_t at = 0;
        Put(line, (size_t)n);
        /* The sentence loop of SCSynthWith, without the renderer. */
        while (at < (size_t)n)
        {
            size_t used;
            printf("\t@%zu", at);
            used = Stages(resource.voice, line + at, (size_t)n - at, params);
            if (used == 0) break;
            at += used;
        }
        putchar('\n');
    }
    return 0;
}

int main(int argc, char **argv)
{
    struct SCNarratorParams params;
    CrcInit();
    if (argc == 4 && strcmp(argv[1], "translate") == 0)
    {
        Load(argv[2]);
        return Translate((size_t)atol(argv[3]));
    }
    if (argc == 9 && strcmp(argv[1], "synth") == 0)
    {
        Load(argv[2]);
        Params(argv + 3, &params);
        return Synth(&params);
    }
    if (argc == 9 && strcmp(argv[1], "stages") == 0)
    {
        Load(argv[2]);
        Params(argv + 3, &params);
        return StagesMain(&params);
    }
    if (argc == 9 && strcmp(argv[1], "say") == 0)
    {
        Load(argv[2]);
        Params(argv + 3, &params);
        return Say(&params);
    }
    fprintf(stderr, "usage: see the comment at the top of oracle.c\n");
    return 2;
}

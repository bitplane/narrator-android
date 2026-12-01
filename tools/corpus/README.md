# Corpus

Inputs for `tools/make-golden.sh` that narrator-ts's own corpus doesn't
cover. The bulk of the corpus comes from `fixtures/corpus/` in narrator-ts.

- `translate-edge.txt` - translator edge cases: empty input, `#`, control
  and non-ASCII bytes, words around the 100-character limit. Raw bytes, one
  input per line.

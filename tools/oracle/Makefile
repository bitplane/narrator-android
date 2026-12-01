# Builds the reference runner from an AROS checkout's speechcore.
#   make -C tools/oracle SPEECHCORE=/path/to/AROS/workbench/libs/speechcore
SPEECHCORE ?= $(HOME)/src/tmp/AROS/workbench/libs/speechcore
SOURCES = $(filter-out %/aros_resource.c,$(wildcard $(SPEECHCORE)/*.c))

build/oracle: oracle.c $(SOURCES)
	mkdir -p build
	$(CC) -O2 -g -Wall -Wextra -I$(SPEECHCORE) -o $@ oracle.c $(SOURCES)

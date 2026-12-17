# Benchmarks and figures. `make results` regenerates every plot from scratch
# (about 20 minutes; needs scripts/fetch-genomes.sh first and matplotlib).
GRADLE ?= ./gradlew
PYTHON ?= python3

.PHONY: results bench plots indexes

results: bench plots

bench:
	$(GRADLE) :core:jmh :core:benchStats

plots:
	$(PYTHON) scripts/plots.py

# FM-indexes for the API: data/indexes/<id>/<sequence>.fmi for every genome in
# data/genomes.yaml (run scripts/fetch-genomes.sh first). docker compose mounts them.
indexes:
	$(GRADLE) :cli:installDist
	awk '/id:/ {id=$$NF} /accession:/ {print id, $$NF}' data/genomes.yaml | while read id acc; do \
		cli/build/install/genomescan/bin/genomescan index data/genomes/$$acc.fasta data/indexes/$$id || exit 1; \
	done

# Benchmarks and figures. `make results` regenerates every plot from scratch
# (about 20 minutes; needs scripts/fetch-genomes.sh first and matplotlib).
GRADLE ?= ./gradlew
PYTHON ?= python3

.PHONY: results bench plots

results: bench plots

bench:
	$(GRADLE) :core:jmh :core:benchStats

plots:
	$(PYTHON) scripts/plots.py

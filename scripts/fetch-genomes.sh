#!/usr/bin/env bash
# Download every genome listed in data/genomes.yaml from NCBI and verify its sha256.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
mkdir -p "$root/data/genomes"

awk '/accession:/ {acc=$NF} /sha256:/ {print acc, $NF}' "$root/data/genomes.yaml" |
while read -r acc sha; do
  out="$root/data/genomes/$acc.fasta"
  if [[ ! -f "$out" ]]; then
    echo "Downloading $acc"
    curl -sSf -m 600 -o "$out.part" \
      "https://eutils.ncbi.nlm.nih.gov/entrez/eutils/efetch.fcgi?db=nuccore&id=$acc&rettype=fasta&retmode=text"
    mv "$out.part" "$out"
  fi
  got="$(shasum -a 256 "$out" | cut -d' ' -f1)"
  if [[ "$got" != "$sha" ]]; then
    echo "Checksum mismatch for $acc: expected $sha, got $got" >&2
    exit 1
  fi
  echo "$acc OK"
done

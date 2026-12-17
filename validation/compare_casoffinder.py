#!/usr/bin/env python3
"""Compare GenomeScan CRISPR output with Cas-OFFinder 2.4.x on the same guides.

    make-input  GUIDES GENOME_DIR K PAM   write a Cas-OFFinder input file to stdout
    compare     GUIDES GENOMESCAN_TSV CASOFFINDER_OUT
                                          report hits found by only one tool; exit 1 on any difference

Sites are compared as (spacer, chromosome ID, 0-based start on +, strand, mismatches),
plus the target sequence and which bases are marked as mismatches (lower case).

Cas-OFFinder rows whose site sequence is shorter than the pattern (padded with spaces)
are windows that run past the end of a chromosome. They can't be real sites, so they
are counted and listed separately instead of as disagreements.
Standard library only.
"""
import sys


def read_guides(path):
    guides = {}
    for line in open(path):
        line = line.strip()
        if not line or line.startswith("#"):
            continue
        fields = line.split()
        guides[fields[0]] = fields[1] if len(fields) > 1 else fields[0]
    return guides


def make_input(guides_path, genome_dir, k, pam):
    print(genome_dir)
    spacers = list(read_guides(guides_path).values())
    print("N" * len(spacers[0]) + pam)
    for s in spacers:
        print(f"{s}{'N' * len(pam)} {k}")


def genomescan_sites(path, guides):
    sites = {}
    for line in open(path):
        if line.startswith("guide\t"):
            continue
        guide, chrom, start, _end, strand, mm, target, _pam = line.rstrip("\n").split("\t")
        key = (guides[guide], chrom.split()[0], int(start) - 1, strand, int(mm))
        sites[key] = target
    return sites


def casoffinder_sites(path, pam_len):
    sites, past_end = {}, []
    for line in open(path):
        if not line.strip() or line.startswith("#"):
            continue
        query, chrom, pos, dna, strand, mm = line.rstrip("\n").split("\t")[:6]
        key = (query[:-pam_len].upper(), chrom.split()[0], int(pos), strand, int(mm))
        if len(dna.strip()) < len(query):
            past_end.append(key)
        else:
            sites[key] = dna
    return sites, past_end


def compare(guides_path, genomescan_path, casoffinder_path):
    guides = read_guides(guides_path)
    ours = genomescan_sites(genomescan_path, guides)
    theirs, past_end = casoffinder_sites(casoffinder_path, pam_len=3)
    only_ours = sorted(ours.keys() - theirs.keys())
    only_theirs = sorted(theirs.keys() - ours.keys())
    target_diff = sorted(k for k in ours.keys() & theirs.keys() if ours[k] != theirs[k])

    print(f"GenomeScan sites:   {len(ours)}")
    print(f"Cas-OFFinder sites: {len(theirs)} (plus {len(past_end)} rows running past a chromosome end, "
          f"at starts {sorted({k[2] for k in past_end})}, ignored)")
    print(f"In both:            {len(ours.keys() & theirs.keys())}")
    for title, keys, source in (("Only GenomeScan", only_ours, ours),
                                ("Only Cas-OFFinder", only_theirs, theirs),
                                ("Same site, different target string", target_diff, ours)):
        print(f"{title}: {len(keys)}")
        for k in keys[:20]:
            extra = f"  ours={ours[k]} theirs={theirs[k]}" if source is ours and k in theirs else f"  {source[k]}"
            print("   ", *k, extra)
    return 1 if (only_ours or only_theirs or target_diff) else 0


if __name__ == "__main__":
    if len(sys.argv) == 6 and sys.argv[1] == "make-input":
        make_input(sys.argv[2], sys.argv[3], int(sys.argv[4]), sys.argv[5])
    elif len(sys.argv) == 5 and sys.argv[1] == "compare":
        sys.exit(compare(*sys.argv[2:5]))
    else:
        sys.exit(__doc__)

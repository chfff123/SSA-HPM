# Hardware snapshots

These source trees name the hardware used in each comparison. The upstream Chipyard commit is `ee46501fcbc2b8ee5fec738ff370e0b25f2b912c`. The Rocket Chip submodule commit for the precise source release is `8f1e33b253e3bce741861c0a2e3ba8b7ff85b292`. Source hashes and the corresponding upstream notices accompany the snapshots. [Upstream file identities](precise/verified.json) · [Notices](upstream-notices/)

## Precise baseline

Use fresh Chipyard and Rocket Chip working trees at the revisions above. Set `HW` to the absolute path of this directory and `CHIPYARD` to the fresh Chipyard checkout. Apply the two patches in their respective repositories.

```bash
git -C "$CHIPYARD" apply --check "$HW/precise/chipyard.patch"
git -C "$CHIPYARD/generators/rocket-chip" apply --check "$HW/precise/rocket-chip.patch"
git -C "$CHIPYARD" apply "$HW/precise/chipyard.patch"
git -C "$CHIPYARD/generators/rocket-chip" apply "$HW/precise/rocket-chip.patch"
```

The source release records the input and output SHA-256 of each affected file. The release preparation reapplied both patches to files from the pinned revisions and checked the resulting compiled-source identities. Study 06 contains the simulation, synthesis and physical implementation materials. [Patch identity check](../verification/precise-source.json)

## Tagged writeback

The six files under `tagged/generators/` form the complete frozen source overlay for the modified design. The paths follow the Chipyard layout, including the Rocket Chip submodule. Copy that directory tree over a fresh checkout for this variant, then follow the build and verification material in study 10. Its incremental patch applies to the previous address-indexed implementation. The source manifest records both versions. [Chisel source](tagged/generators/) · [Per-file hashes](tagged/source.json) · [Experimental package](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/10-tagged-writeback.tar.gz)

## Boundary-trace comparator

The basic encoder and the repeated-target encoder are under `boundary-trace/rtl/`. The `address-reuse` module matches the RTL retained alongside the bt8r long-window simulator. The integration scripts modify the frozen native Rocket RTL. Study 11 includes the build kit, inputs, original stream and physical reports. The prebuilt long-window simulator is in study 12. [Comparator RTL](boundary-trace/rtl/) · [Integration scripts](boundary-trace/methods/) · [Comparison package](https://github.com/chfff123/SSA-HPM/releases/download/experiments-2026-12-03/11-boundary-trace.tar.gz)

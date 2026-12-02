# Earlier SSA-HPM source revisions

| Directory | Source |
| --- | --- |
| `counter-boundaries/` | Verified source from the first retirement-boundary correction, paired with the corrected `tests/ssa_hpm_stage1_proof.S` in the repository root |
| `counter-boundaries-model/` | The hardware sources present in the early experiment Chipyard worktree, including the enabled trace probe |
| `rom-round2/` | The later ROM worktree, with its corrected Rocket integration |

These snapshots contain the edited Chipyard and Rocket Chip files from the working trees. `source-identities.json` maps each file to the public Release archive members of identical bytes. The common upstream Chipyard and Rocket Chip revisions are listed in the root README. For the associated tests, tools and results, use archives 02 through 04 of `experiments-2026-12-03`.

Later precise, inline, pointer, tagged and boundary-trace changes are documented in the parent hardware directory and experiments 05 through 12. The repository root installs the tagged design.

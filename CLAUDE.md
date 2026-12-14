# CraftedAdminShop

Paper plugin by SamsSide. Work under the `mc-dev` skill family: its standing rules bind here.

- **Target:** MC 26.3, Java 25, Paper API 26.3.build.258-stable, api-version '26.3'.
- **Package:** `net.samsside.craftedadminshop`. Version lives in `pom.xml` only; never bump unless told.
- **Gates:** `./check.sh` (mvn verify) and `./scripts/exploit-audit.sh`. Both, whole, quoted, every change.
- **Planning docs:** `docs/planning/specs/`, `docs/planning/plans/` (plan with `mc-plan`, build with `mc-plan-execute`).
- Test server: coral a8e7c4b4  (opt-in server lane: mc-testing may upload this plugin's jar there; every other server is production, read-only — see mc-servers)
- **Git:** feature branches; no AI attribution in commits; finished branches get pushed, PR'd and merged (no AI attribution in the PR either).

## Local notes
(What's specific to this plugin: architecture, quirks, decisions worth remembering.)

- 2.0 is config-file shops (no editor, no player command); Crafted Survival's shop files live in
  `~/dev/CraftedSurvival/main/rollouts/2026-12-14-craftedadminshop-2.0/`, never in this public repo.
- CraftedEconomy 1.3.0 is not on a public repository: run `scripts/setup-deps.sh` once to install it into `~/.m2`.

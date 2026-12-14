# CraftedAdminShop

Paper plugin by SamsSide. Work under the `mc-dev` skill family: its standing rules bind here.

- **Target:** MC 1.21, Java 21, Paper API `1.21.11-R0.1-SNAPSHOT`, `api-version: '1.21'`.
- **Package:** `net.samsside.craftedadminshop`. Version lives in `pom.xml` only; never bump unless told.
- **Gates:** `./check.sh` (mvn verify) and `./scripts/exploit-audit.sh`. Both, whole, quoted, every change.
- **Planning docs:** `docs/planning/specs/`, `docs/planning/plans/` (plan with `mc-plan`, build with `mc-plan-execute`).
- Test server: coral a8e7c4b4  (opt-in server lane: mc-testing may upload this plugin's jar there; every other server is production, read-only — see mc-servers)
- **Git:** feature branches; no AI attribution in commits; finished branches get pushed, PR'd and merged (no AI attribution in the PR either).

## Local notes
(What's specific to this plugin: architecture, quirks, decisions worth remembering.)

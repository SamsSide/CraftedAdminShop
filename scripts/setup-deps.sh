#!/usr/bin/env bash
# setup-deps.sh — install CraftedEconomy 1.3.0 into ~/.m2 if it is missing.
# CraftedAdminShop soft-depends on it and it is not published to a remote repository.
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
jar="$HOME/.m2/repository/net/craftedsurvival/CraftedEconomy/1.3.0/CraftedEconomy-1.3.0.jar"
if [ -f "$jar" ]; then
  echo "setup-deps: CraftedEconomy 1.3.0 already installed ($jar)"
  exit 0
fi
pom="$root/../CraftedEconomy/pom.xml"
if [ ! -f "$pom" ]; then
  echo "setup-deps: $root/../CraftedEconomy not found. Clone the CraftedEconomy repo next to this one (check out 1.3.0) and re-run." >&2
  exit 1
fi
command -v mvn >/dev/null || { echo "setup-deps: mvn not on PATH" >&2; exit 2; }
mvn -q -f "$pom" install -DskipTests
if [ ! -f "$jar" ]; then
  echo "setup-deps: the install finished but $jar is missing. Check that $root/../CraftedEconomy is at version 1.3.0 (pom.xml) and re-run." >&2
  exit 3
fi
echo "setup-deps: installed CraftedEconomy 1.3.0"

# CraftedAdminShop 2.0 (one shop plugin) — planning questions, 14 Dec 2026

Roadmap: BU2.11. Asked through the ops session as clickable questions; recommended option first.
Sam's answers are in [2026-12-14-shops-answers.md](2026-12-14-shops-answers.md).

## Facts found before asking (not questions)

- **Shards are a physical item today**, not a balance: ItemsAdder `craftedsurvival:shard`. CraftedCratesAddon pays them
  with `iagive %player% craftedsurvival:shard %amount% silent`; CraftedShardShop 1.0.1 counts and removes them from the
  inventory by ItemsAdder id. Voting Tokens are the same (`craftedsurvival:voting_token`, CraftedVoteShop 1.0.0).
- **The server shop** (CraftedAdminShop 1.0.1, DeluxeMenus `cosmetic_shop` + 12 sub-menus) sells 229 furniture and
  plushie items for diamonds (108 at 5, 121 at 10), all buy-only: no sell price is in use.
- **The "bought a tag twice" bug:** CraftedShardShop never checks whether the player already owns a cosmetic. Each
  click runs `lp user {player} permission set cc.tag.apex true server=redsmp` again and takes the shards again. The
  click itself is atomic (no race), but nothing stops a second, deliberate or accidental, purchase of something owned.
- Cosmetic ownership lives in LuckPerms nodes (`cc.<type>.<id>`, context `server=redsmp`), read by CraftedCosmetics.
  CraftedCratesAddon keeps its own ownership table (duplicate → shards), which the shard shop never updates.
- `/shop` belongs to the player-shop plugin (Shop, `commandAlias: 'shop'`); `/voteshop` clashes with VotingPlugin.
- NPCs today: `voteShop` → player command `custom1`; `furnitureShop` → `custom2`; `shardShop` → console
  `dm open shardshop %player_name%`.
- Red SMP runs CraftedEconomy 1.3.0 (jar still named 1.2.2). The old shops keep no purchase history (console lines only).
- Hidden console-only products: vote shop `golden_carrots` (1), `bottles_of_enchanting` (1), `monthly_key` (140);
  shard shop `diamond` (1 shard → 1 diamond).

## Batch 1

**Q1. Name of the plugin/repo?** a) CraftedShops (Recommended) · b) CraftedShop · c) CraftedMarket.

**Q2. Shards: stay a physical item, or become a virtual balance?** a) Stay an item for now, virtual supported for
later (Recommended) · b) Become virtual now (deposit step, crate/Pirate/Advent config changes, no trading) · c)
Virtual with a redeemable voucher item.

**Q3. Which servers run it?** a) Red SMP only, SQLite (Recommended) · b) Red SMP + Hub/Legacy, shared MariaDB.

**Q4. When does it go live?** a) With the big update, on CraftedEconomy 1.3.0 (Recommended) · b) Sooner, via Vault.

## Batch 2

**Q5. How should a shop grant a cosmetic?** a) Same LuckPerms node, `server=redsmp`, via the LuckPerms API, and mark
it owned in CraftedCratesAddon (Recommended) · b) Same node only · c) Network-wide node.

**Q6. How should each currency look?** a) Own colour + symbol: shards light purple `28 ✦`, tokens gold `4 ✪`
(Recommended) · b) ItemsAdder font icons on Java, Unicode on Bedrock · c) Words.

**Q7. When does a purchase ask "Are you sure?"** a) One-time things and anything at/over a per-shop price
(Recommended) · b) Every purchase · c) Never.

**Q8. Buy limits for the migrated items?** a) None by default except cosmetics (once each); Sam adds limits in-game
(Recommended) · b) Set some now.

## Batch 3

**Q9. What do players type?** a) `/shops` hub + `/shops <id>`; NPCs open their shop directly (Recommended) · b) Same
plus `/shardshop`, `/cosmeticshop`, `/tokenshop` · c) No player command, NPCs only.

**Q10. Bedrock: chest menus or forms?** a) Same chest menus, taps, chest confirm screens (Recommended) · b) Native
Bedrock forms.

**Q11. How far should the in-game editor go?** a) Full admin editor menu (hold item / pick cosmetic, price, currency,
limits, confirm, grants; move/edit/delete; writes YAML keeping comments) (Recommended) · b) Commands only · c) Commands
first, menu later.

**Q12. Selling to the server?** a) Not in 2.0 (Recommended) · b) Yes, per-item sell prices.

## Batch 4

**Q13. Layout of the furniture/plushie shop?** a) One shop with category buttons and pages, centred (Recommended) ·
b) Copy today's 13 menus slot for slot.

**Q14. Preview button (PL.26)?** a) Right-click / confirm-screen preview; per-item preview command for cosmetics,
empty until CraftedCosmetics 3.0 (Recommended) · b) No preview in 2.0.

**Q15. Purchase log?** a) Database + `/shops history <player>` + daily text log (Recommended) · b) Same plus a Discord
webhook for big purchases.

**Q16. Hidden console-only products?** a) Drop them in the import (Recommended) · b) Import as hidden entries.

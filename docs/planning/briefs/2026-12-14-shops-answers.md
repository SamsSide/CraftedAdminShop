# CraftedAdminShop 2.0 (one shop plugin) — Sam's answers, 14 Dec 2026

Roadmap: BU2.11. Questions: [2026-12-14-shops-questions.md](2026-12-14-shops-questions.md). Relayed by the ops
session from Sam's clickable answers.

## Batch 1

- **Q1 name:** **CraftedAdminShop** (Sam typed it). No new repo: the plugin is built as **CraftedAdminShop 2.0.0** in
  the existing repo (`SamsSide/CraftedAdminShop`, was 1.0.1). It grows from the server shop into the one shop plugin
  that also replaces CraftedVoteShop and CraftedShardShop. Keep its data and commands compatible where sensible.
- **Q2 shards:** stay a physical item for now; a virtual currency type is supported for later.
- **Q3 servers:** Red SMP only, SQLite.
- **Q4 timing:** goes live with the big update, on CraftedEconomy 1.3.0. Fact correction from the ops session: Red SMP
  already runs CraftedEconomy 1.3.0 (log: "Enabling CraftedEconomy v1.3.0"; the jar is still named
  `CraftedEconomy-1.2.2.jar`). Use 1.3.0's static `CraftedEconomy.getAPI()`.

## Batch 2

- **Q5 cosmetic grants:** the same LuckPerms node, `server=redsmp`, set through the LuckPerms API, **and** marked owned
  in CraftedCratesAddon.
- **Q6 currency look:** own colour + symbol, but the symbol is **our own Figma icon, never an emoji or Unicode** on
  Java. Draw a shard icon and a Voting Token icon in Figma (the UI-redesign file, new page, flat craftedui
  pixel style) and add them as ItemsAdder font images. Diamonds use the existing Figma diamond icon, the IA font image
  `crafteddesign:sb_f_diamonds`, written in `<white>` after the aqua number. Bedrock gets a plain Unicode fallback
  (Floodgate check). Shards: light purple amount; Voting Tokens: gold amount. (Standing rule in `~/.claude/CLAUDE.md`:
  "Every currency and stat icon is our own Figma icon".)
- **Q7 confirm:** a confirm screen for one-time/cosmetic buys and for anything over a per-shop price; cheap repeat buys
  are one click.
- **Q8 limits:** only ownership for cosmetics at launch; Sam adds per-item limits in-game later.

## Batches 3–5

- **Q9 commands:** **NPC only.** Players get no command at all. Keep only an admin/console command an NPC runs to open
  a given shop for a player (`cas open <shop> <player>`), plus reload.
- **Q10 Bedrock:** the same chest menus with simple taps.
- **Q11 editing:** **everything is config files on the server.** No in-game editor menu and no editing commands. Staff
  edit the YAML and reload.
- **Q12 selling:** no selling to the server in 2.0.
- **Q13 furniture/plushie shop:** one shop with category buttons and pages, centred rows.
- **Q14 preview:** a preview button (right-click). Cosmetics get a preview command per item, left empty until
  CraftedCosmetics 3.0.
- **Q15 purchase log:** purchases saved in the database, a history command for staff (an admin sub-command, since
  players have no command), and a daily text log. No Discord webhook.
- **Q16 hidden products:** dropped when the shop files are generated.
- **Q17 repo:** stays public (MIT) with generic example shops; releases go on GitHub.
- **Q18 today's items and prices:** generate the network's shop files **now**, not with a one-off `/cas import`.
  Because the repo is public, the generated Crafted Survival shop files stay **out of the repo and the jar**: they go
  into the ops folder as a rollout, `~/dev/CraftedSurvival/main/rollouts/<date>-craftedadminshop-2.0/config/…`
  (configs are git-ignored there). The jar ships generic examples only. The generated files are used on Testing for
  the hand-test.
- **Q19 old console buy command:** dropped.

The standing UI rules apply (global CLAUDE.md): money is aqua + the Figma glyph `crafteddesign:sb_f_diamonds` in
`<white>` (♦ on Bedrock), every currency gets a Figma icon, rows centred.

## Rule update (Sam, 14 Dec, after the batches)

Bedrock sees the **same Figma icons** (diamond, shards, tokens): the Bedrock pack is being rebuilt to carry the
ItemsAdder glyphs. The glyph goes to everyone; a config safety switch (off by default, `bedrock.unicode-fallback`)
swaps in the Unicode fallback (♦ etc.) for Floodgate viewers only. The global CLAUDE.md UI rules match.

## Rule update (Sam, 14 Dec, during the build)

Centre only button/option rows and small fixed sets (nav rows, confirm rows, category pickers). Lists of items that
come and go (shop stock pages, furniture/plushie items in a category, cosmetics in the shop, purchase history) are
**not** centred: they fill from the top-left, row by row, with a short last row left-aligned.

## Rule update (Sam, 14 Dec, during the build): menu sounds

Every menu plays the shared vanilla sound set from `~/.claude/CLAUDE.md` (UI rules → "Every menu makes sounds"): open
`item.book.page_turn` 0.6/1.0, click `ui.button.click` 0.4/1.0, back/close `ui.button.click` 0.4/0.8, page
`item.book.page_turn` 0.6/1.3, success `entity.experience_orb.pickup` 0.7/1.2, big reward `entity.player.levelup`
0.7/1.0, error `block.note_block.bass` 0.8/0.6, toggle `block.note_block.pling` 0.6/1.6 on, 0.8 off, confirm prompt
`block.note_block.chime` 0.6/1.0. One sound per click (the result sound replaces the click sound), none on filler; an
NPC open plays only the open sound. Configurable in config.yml `sounds:` (`enabled` + sound/volume/pitch per event).
In the shop: success on a buy, error on not enough / owned / limit / locked, chime when the confirm screen opens.

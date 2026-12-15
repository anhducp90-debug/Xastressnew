# WIMM LIFE – Integration Pack v2.0

## What this pack provides
- 12 playable pet character definitions (minimum requested: 10).
- Six progression stages for each character.
- Unlock conditions, rarity, palette, personality, base attributes, expression sets, animation set references, rig IDs, equipment slots, and asset paths.
- Shared animation catalog.
- Item/cosmetic/furniture catalog.
- Mission definitions tied to validated finance events.
- XP/Gem economy configuration and level curve.
- Vietnamese and English UI strings.
- JSON Schema and example API/event contracts.

## Important distinction: data vs. finished 3D files
This pack contains integration-ready metadata/configuration and references to expected asset files. It does **not** contain finished character meshes, textures, rigged GLB/FBX models, or exported animation clips for every character. Their paths and naming conventions are defined in the catalog and must be populated by the 3D production pipeline. Do not ship the app with missing models; use a bundled placeholder or fallback avatar until each asset is exported.

## Character roster
1. Wimmi – fox – default starter
2. Mimi – cat
3. Bunbun – rabbit
4. Bobi – dog
5. Pando – panda
6. Kiko – red panda
7. Lumi – deer
8. Toto – otter
9. Pipi – chick
10. Nori – hedgehog
11. Sora – owl
12. Aria – unicorn

## Suggested integration
1. Import `data/characters.json` and validate it against `schemas/character-catalog.schema.json`.
2. Load `data/economy.json` server-side; do not trust client-calculated XP or Gem balances.
3. Subscribe the game service to validated finance domain events as shown in `examples/finance-event.example.json`.
4. Store reward ledger entries with unique idempotency keys.
5. Load character model paths from `assets` fields. If a path is unavailable, show a fallback model and mark the asset as not ready in the build pipeline.
6. Use `data/locales.json` for Vietnamese/English UI strings.
7. Use `data/missions.json` to configure missions; evaluate conditions on the server.

## Runtime recommendations
- 3D interchange: glTF 2.0 / GLB.
- Coordinate system: Y-up; 1 unit = 1 meter.
- Texture: PNG source, WebP/KTX2 for runtime as supported.
- Character exports: one GLB per character stage or one GLB with named scene variants.
- Animation: named clips matching `data/animations.json`.
- Mobile: create LODs, compress textures, keep draw calls low, and test on target devices.
- Keep bone names and attachment slots stable across character stages.

## Finance safety
- XP and Gem are game-only.
- Real balances stay in the finance service.
- Never reward spending amount, borrowing, or unnecessary purchases.
- Do not expose transaction amounts or sensitive descriptions in game events unless strictly necessary.
- Pet cannot die, run away, starve, lose levels, or punish inactivity.
- User can disable WIMM LIFE without losing core finance features.

## Asset production status
Character records are metadata-ready. GLB/FBX models, textures, rigs, and animation files remain production tasks. Paths are contracts, not proof that binary assets exist.


## v3.0 production assets included
- 72 actual GLB character files: 12 characters x 6 growth stages.
- 15 simple GLB item/furniture props.
- 24 PNG character icon/portrait files (transparent background).
- 15 PNG item icons.
- Three.js loader and procedural idle/jump/cheer/sleep/wave motion helper.
- `data/asset-index.json` lists all shipped files and sizes.

## Runtime limitations
Character models are static meshes, not skeletal-rigged characters. The animation helper moves/scales/rotates the complete model, not individual limbs or facial bones. For a fully animated premium game character, commission or create a rigged GLB with skeletal animation and replace the static model while keeping the same character IDs, stage IDs, and clip names.

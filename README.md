# Godzilla -0.0 - Forge 1.20.1 port

Port of `Gojidraw_Godzillaminuszero010.mcaddon` (Bedrock) to Forge 1.20.1 using GeckoLib 4.4.9.

## Stage 1 (done): model, animations, sounds, spawn egg
## Stage 2 (this build): combat and health
- Full state machine from the Bedrock mark_variant groups: spawning, idle, claw x2, bite, stomp x2, tail swing,
  3 roars, breathing, corpse phases. Timers and attack weights are copied from the behaviour JSON.
- Attacks use the exact timings, offsets, radii, damage and knockback from the animation timeline / mcfunctions.
- Stomp, claw and bite make a crater; the tail swing sweeps the terrain (respects the mobGriefing gamerule).
- Health pool of 521,788 (vanilla caps at 1,024), hit cap 30,500, regeneration on big hits and when low,
  boss bar (range 64), 5-damage footsteps every 2.5 s of walking.
- "Death": he drops, heals for 50 s and wakes up again. Flint and steel on the body burns it for good;
  any other right-click wakes him early. /kill removes him for real.
- Targets everything except passive animals, fish, bats, allays, armor stands and tagged entities.
- Hitbox is 12 wide instead of Bedrock's 5 so he can actually be hit (GojiStats.LAND_WIDTH).

All numbers live in `GojiStats.java`.

## Not done yet
Stage 3: heat ray (atomic breath, breath split, nuke, fallout), dorsal glow stages, particles, camera shake / flash.
Stage 4: items, larp mode, omen / village / ocean spawning, one-Godzilla-per-world rule, loot drops.
The heat ray is switched off until stage 3 (`GojiStats.HEAT_RAY_ENABLED`).

## Build
1. JDK 17. Copy `gradlew`, `gradlew.bat` and `gradle/` from the Forge 1.20.1 MDK into this folder.
2. `./gradlew build` -> jar in `build/libs/` (the one without `-sources`).
3. Put it and GeckoLib 4.4.9 (Forge 1.20.1) in your `mods` folder.
4. `/summon gojidraw_mz:g_minus_zero` or use the spawn egg.

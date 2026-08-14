# Stealth, attention, and encumbrance

Rotwire adds a server-authoritative survival loop around what the player
carries and how much attention their actions create. The system is configured
in `rotwire-survival.toml`.

## Player loop

A player is **quiet** only while all three conditions are true:

1. the player is crouching;
2. carried weight is in the `LIGHT` tier;
3. the player has not fired, attacked, or broken a non-instant block during
   the configured loud-action grace period.

The HUD reports **EXPOSED** whenever any quiet condition is not met. Exposed
does not mean the player has already been detected; it means infected may use
their normal targeting behavior instead of the quiet-player suspicion window.

Quiet players are not automatically assigned as infected targets. Infected
that can see a quiet player inside their view cone instead build suspicion.
Suspicion rises faster at close range, immediately completes inside the close
detection radius, and decays while sight is broken or the player stays outside
the view cone. Brutes use the configured suspicion multiplier.

Detection is not an instant disengage tool. Once an infected has acquired a
player, it retains that target for the alert-memory interval. Directly
attacking an infected always reveals the attacker to that mob.

Mobs spawned by The Hordes bypass stealth suppression. The Hordes remains the
owner of its tracking goal, so horde mobs continue pursuing their assigned
player without a suspicion window or Rotwire distance cap.

## Noise and investigation

Loud actions create a position and radius for nearby infected to investigate:

| Action | Default radius |
|---|---:|
| Suppressed PointBlank fire | 12 blocks |
| Unsuppressed PointBlank fire | 96 blocks |
| Melee attack against affected infected | 16 blocks |
| Breaking a non-instant block | 4 blocks maximum |

Block placement does not create a Rotwire investigation cue. Durable block
breaking is deliberately audible only to infected within four blocks; rain and
storms can reduce that effective range further. The configured value is capped
at four so an older `20.0` assignment cannot restore the former broad alert.

PointBlank suppression is determined from the active attachment item IDs and
attachment groups, not from a guessed sound-name convention.

When ZombieTactics 1.3.3 is installed and
`replaceZombieTacticsMarkers = true`, Rotwire rejects that mod's automatic
marker entities. Every configured sound submits a radius-bounded
`INVESTIGATE` intent directly to Rotwire's coordinated infected controller, so
a 12-block suppressed shot cannot leak into ZombieTactics' global marker
range. A current hunt or settlement assault outranks investigation and cannot
have its route replaced by a new sound.

For entity types in `rotwire:coordinated_hostiles`, the same controller owns
`HUNT`, `ASSAULT`, and `INVESTIGATE` movement. When
`suppressZombieTacticsMovementGoals = true`, Rotwire removes ZombieTactics'
mining and marker-pathing goals from those entities. With
`suppressZombieTacticsCollisionClimbing = true`, it also disables the global
collision boost that otherwise makes blocked zombie stacks bounce repeatedly.
Building-encounter and Horde-event infected may use Rotwire's tagged
progressive breaching. Ambient breaching is disabled by default except while a
coordinated infected actively hunts a survivor or non-creative player. That
exception opens tagged fences or gates immediately after a failed route and may
start the same guarded structural lane only after persistent route evidence.

## Carried weight

Weight includes the main inventory, armor, offhand, and an equipped Traveler's
Backpack. Stored Traveler's Backpack items also include their storage slots,
tools, upgrades, and fluid tanks. Rotwire only reads backpack state.

Stackable items contribute their category's per-item weight multiplied by the
actual item count. There is no minimum-stack charge, and an item's maximum
stack size does not affect its weight. Equipment uses larger per-item values
that normally apply to a single unstackable item.

Classification uses the first matching rule in this order: weightless,
light/heavy equipment, firearm, armor, item-density tags, block, unstackable,
then default. The available override tags are:

- `rotwire:encumbrance/weightless`
- `rotwire:encumbrance/tiny`
- `rotwire:encumbrance/light`
- `rotwire:encumbrance/dense`
- `rotwire:encumbrance/very_dense`
- `rotwire:encumbrance/equipment/light`
- `rotwire:encumbrance/equipment/heavy`

For example, the defaults make 25 cobblestone weigh `3.0`, 30 sticks weigh
`0.6`, and 16 coal weigh `1.28`. A light firearm weighs `1.25`, a normal
firearm `2.5`, and a heavy firearm `4.0`; a full cobblestone stack weighs
`7.68`. Unmapped modded items still receive an automatic fallback.

The default tiers and movement penalties are:

| Tier | Weight | Speed penalty | Quiet movement |
|---|---:|---:|---:|
| Light | up to 16 | 0% | yes, while crouched |
| Burdened | over 16 through 25 | 10% | no |
| Heavy | over 25 through 40 | 20% | no |
| Overloaded | over 40 | 35% | no |

The compact lower-right HUD shows current load, tier, quiet/exposed state, and
a suspicion bar while any nearby infected is evaluating the player. It shifts
up while chat is open so the text-entry area remains unobstructed.

The player inventory also shows a compact weight indicator to the right of the
recipe-book button. Its number is current carried weight, its color is the
current tier, and its segmented bar shows progress toward the configured Heavy
boundary. Hovering it lists the server's live tier thresholds and movement
penalties.

## Configuration and displayed values

The Java values in `SurvivalSystemsConfig` are defaults for a newly generated
`rotwire-survival.toml`. NeoForge preserves assignments already stored in an
existing TOML when the mod is rebuilt with different defaults.

Encumbrance calculations, movement penalties, the lower-right HUD, and the
inventory tooltip all use the same active logical-server configuration. The
server sends the live thresholds and penalties to the client, so the display
does not maintain a second hard-coded balance table. Stop the game or server
before editing the TOML. Deleting it regenerates every survival-system setting,
not only the encumbrance tiers.

## Local horde pressure

The same effective attention range used to alert nearby infected now feeds
short-lived combat pressure when the source is inside a mapped city. Weather
masking therefore reduces both immediate investigation range and pressure
gain. Isolated defensive shots burn away quickly; sustained unsuppressed fire
contributes much more than suppressed fire, and city danger multiplies every
contribution. See [Event-driven local hordes](local-hordes.md) for pursuit
confidence, escape, and settlement handoff.

# Performance inventory: server tick and client frame

What LDMovingElevators costs a server and a client, what was measured and what was only argued from
reading code, and which improvements were taken. Modelled on City Super Mod's performance inventory:
measure the unmodified build first, mark every finding as measured or argued, fix one thing at a
time with a before and after, and keep a list of what was not taken and why.

**Read the [2026-12-22 round](#second-round-2026-12-22) first.** It has figures from a live server,
and they overturn this round's main conclusion about the server.

Recorded 2026-12-06 on `forge-1.12`. The baseline is HEAD `5f06fff4`, unmodified apart from the
harness itself. The "after" build is that HEAD plus the fixes below. Both builds ran on the dev
dedicated server with the dev client joined (`launch.py start`), and each was measured with
`run.py`. A game launched from another launcher was running on the same machine both times, so
treat client figures as a direction only (see the noise notes in [README.md](README.md)).

## Scenes

| Scenario | What it holds |
|---|---|
| `performance` | 1,160 door blocks (290 two-by-two doorways, half held open by redstone), no elevators near them, player watching |
| `panel_performance` | 80 landing, bank and car panels on one wall, all in draw range |
| `city_no_doors` (new) | the same district with `doors none`, to split the client's block-entity time between controllers and doors |
| `city` (new) | 100 idle elevators of four floors, 3x3x3 cabins, a double doorway at every landing (400 controllers, 1,600 door blocks), all built by `/elevator install`, player hovering over the middle |

`city` is the scale question the earlier door work never measured: a district of whole elevators,
not doors on their own. It also takes the section profile and a CPU sample of the server thread.

## Baseline (HEAD, unmodified)

| Metric | Value |
|---|---|
| `performance`: server door ticking | 158 µs/tick (0.14 µs a door block) |
| `performance`: server mean tick | 0.95 ms |
| `performance`: client render work, mean / p99 | 2.91 / 9.68 ms |
| `panel_performance`: client block entities | 1.09 ms a frame |
| `city`: server mean tick | 1.62-1.70 ms (two runs) |
| `city`: door ticking | 267-269 µs/tick (0.17 µs a door block) |
| `city`: controller ticking | 45 µs/tick (0.11 µs a controller) |
| `city`: CPU sample of the server thread, 10 s at 1 ms | `movingelevators` 9.5% of busy samples, nearly all `ElevatorDoorBlockEntity.update` (of which 2% the power refresh walking its doorway); the capability's world-tick handler, which updates every elevator, not visible (under 0.5%) |

**The server is in good shape.** At a hundred idle elevators the mod's own work is about 0.3 ms of a
1.7 ms tick, almost all of it door ticking at 0.17 µs a door block. The world-tick handler that
updates every elevator did not show in the sample. The earlier door work (gating the nearest-cabin
check on a geometry version, the per-chunk index, the cached capability and power) is holding.

**The client is where the remaining cost is.** Looking down over the same district (the `city`
scenario's camera, pitched 60 degrees), block entities took **1.02 ms of a 2.0 ms frame** of render
work, after the fixes below (median of three). That is 1,600 door blocks and 400 controller faces in
view. The doors are already drawn in Forge's shared batch; the controller faces are not (C1). An
earlier, ad-hoc profile from an unpitched camera put block entities under 1% of the frame and was
wrong about the view, so it is not used here.

## Fix status

| ID | What | Before | After |
|---|---|---|---|
| S1 | `ElevatorGroupCapability.add` bumps the groups version only when a floor is really added (`ElevatorGroup.add` now says whether it inserted). Every controller re-joins on its first tick after each chunk load, so the bump made every loaded door drop its cached landing and look it up again, with nothing changed. A new floor must still bump it: a door whose own controller had not yet joined cached no group, and has no layout version to watch | argued: about 0.3-1 µs a loaded door on the tick after each chunk load holding a controller | removed. Not separable in the idle scenes, which hold their chunks (city 266 µs doors, against 267-269) |
| S5 | `RemoteControllerBlockEntity` updates comparators and registers its comparator listener on the server only. On the client, every sync replaced the group object, so each panel re-registered a listener on a throwaway copy and notified its neighbours every 40 ticks | argued | removed. Comparator behaviour checked by `hall_call_and_doors` (the call panel's comparator) |
| C1 (part) | Controller and remote-panel buttons: `ElevatorInputBlockEntity.buttonStates()` answers "lit", "up" and "down" from one elevator lookup instead of three or four a frame, and the light is read from one `BlockPos` instead of three. Same answers as before by construction (a controller's `initialized` guard kept) | argued | screenshots: no change on any controller (the only differing pixels are terrain and sky); top- and bottom-floor buttons grey out as before. City block entities 1.16 ms afterwards against 1.02 before, inside the client's ~20% cross-session noise, so no gain is claimed |

Also measured after, cross-session (about 5% server noise): `performance` door ticking 151-158 µs
(158 before), mean tick 0.82-1.19 ms (0.95); `city` mean tick 1.37-1.44 ms (1.62-1.70), doors
262-266 µs, controllers 44-45 µs; `panel_performance` block entities 1.12 ms (1.09). None of those
moves is larger than the noise except the city mean tick. Nothing in these fixes should lower
that, so read it as run-to-run variation, not a gain. The full suite passed on the after build
(84 checks, 0 failed), and again after S1 was corrected (`adoption`, `hall_call_and_doors`,
`close_stops`, `performance`, `city`: 23 checks, 0 failed).

## Findings, ranked

Each finding comes from a read-only pass over the tick and render paths. "Argued" means the cost
was estimated from the code and not measured.

| ID | Where | What | Scales with | Cost | Taken |
|---|---|---|---|---|---|
| S1 | `ElevatorGroupCapability.add` | version bump on every controller re-join | doors loaded x chunk loads with controllers | argued, a spike per chunk load | **yes** |
| S2 | `ElevatorGroup.updateOverload` -> `getCabinOccupancy` | an entity search in the cabin box every 10 ticks for every elevator, loaded or not | elevators | argued 1-3 µs each; **measured: not visible in the city's CPU sample** | no, see below |
| S3 | `ElevatorCollisionHandler` | about 15 short-lived objects per collision box per nearby entity per tick, both sides, while a cabin moves | moving cabins x riders x cabin boxes | argued; JIT escape analysis may already remove much of it | no, see below |
| S4 | `ElevatorGroupCapability.updateGroup`, movement re-sync | every state sync goes to the whole dimension and carries every floor's name and colour | active elevators x players | argued, bandwidth rather than tick | no, see below |
| S5 | `RemoteControllerBlockEntity.update` | client-side comparator work on throwaway groups | remote panels | argued | **yes** |
| S6 | `ControllerBlockEntity`, `ElevatorInputBlockEntity` | controllers tick forever to catch a redstone edge | controllers | **measured 0.11 µs each** (city) | no, see below |
| C1 | `ElevatorInputBlockEntityRenderer` | each controller face is its own Tessellator draw, resolves its elevator 3-4 times a frame, no draw-distance cutoff | controllers in view | **measured: 0.53 ms a frame for 400 controller faces** (`city_no_doors`), about 1.3 µs each, against about 0.4 µs a door block | the lookups, yes; batching: **the next thing to do** |
| C2 | `DisplayBlockEntityRenderer`, render boxes of the display, lobby panel and bank indicator | repeated block-entity lookups, and one new `AxisAlignedBB` a frame for each | displays and bank fixtures in view | argued, tiny | no, see below |
| C3 | `ElevatorDoorBlockBase.getCollisionBoundingBox` | a new rotated box for each collision query | entities moving near doors | argued, tiny | no, see below |

## Not taken, and why

- **S2, skipping the occupancy search for unloaded cabins.** At 100 loaded, idle elevators the
  whole world-tick handler did not show in a CPU sample of the server thread. The case it would help,
  hundreds of elevators in *unloaded* chunks, is real on a city server, but the search returns
  nothing there quickly because vanilla skips unloaded chunks. Worth taking only if a Spark profile
  from a live server puts `getCabinOccupancy` on the list.
- **S3, allocation-free collision.** This is the code that keeps riders from falling through the
  floor, and the fall-through took several rounds to fix. The saving is unmeasured and may be
  nothing after JIT. Take it only with a measured cost: `game_cpu_sample` or `game_heap_histogram`
  during `rides` with several riders, then `rides` passing on both sides of the change.
- **S4, smaller or range-limited syncs.** Sending to nearby players only would need a resync when a
  player comes into range, which is a behaviour change. Leaving floor names out of routine syncs is
  a protocol change between client and server. Neither showed up as tick time.
- **S6, controllers that do not tick.** 0.11 µs a controller. Moving the redstone edge into
  `neighborChanged` changes when in the tick a powered controller calls the car, and when a
  controller joins its elevator during a chunk load. That is real risk for 45 µs at 400 controllers.
- **C1 batching, not yet.** Measured 2026-12-06 with `city` against `city_no_doors` (the same
  district without doorways): of the 1.16 ms of block entities over the city, the 400 controller
  faces take 0.53 ms and the 1,600 door blocks about 0.6 ms. A controller face costs about three
  times a door block, because each is its own Tessellator draw while the doors share Forge's
  batch. Batching them the way the doors were batched (cda024b0) is the next step, with the same
  care over shading and a same-session screenshot comparison.
- **C2, C3.** One `AxisAlignedBB` per fixture per frame, and one per door collision query: too
  small to measure against the noise here.

## Second round, 2026-12-22

### What a live server showed

Ten CPU samples of 25 s each from a live city server (23,949 busy samples, mean tick 21.4 ms):

| Where | µs/tick |
|---|---|
| Elevator tick handler, everything below included | 1,283 |
| ... going round the elevators and deciding nothing was due (self time) | about 860 |
| ... looking for people in the cabin, mostly asking whether chunks are loaded | 231 |
| ... copying the set of sounding fire alarm panels, for each elevator that asked | 217 |
| Writing every elevator for the world save, averaged (every 45 s, so about 90 ms at once) | 102 |
| Door blocks | 52 |

The first round measured 100 loaded elevators and found the handler too small to see. It was right about
those and wrong about a server: **the cost grows with every elevator ever built, loaded or not**, and
with thousands of them it is mostly the processor waiting for memory, one elevator after another. The
exact number on that server is not known; the shape of the profile is reproduced by about 3,000.

### Fixes

The first three were measured with a temporary timer that switched between old and new behaviour every
100 ticks in one session, with 102 real elevators and 3,000 in-memory copies of them in unloaded
chunks. Medians.

| ID | What | Before | After |
|---|---|---|---|
| S2, S7 | A parked elevator with nothing going on is updated every 5 ticks, or every 40 where nothing of it is loaded, going by a schedule kept apart from the elevators. `ElevatorGroup.wake()` ends that early. No entity search for an unloaded cabin | 351 µs/tick with the district loaded, 274 without | 56 and 32 |
| S8 | A parked elevator keeps what it was last saved as until something about it changes | 1.58 ms a save | 0.17 ms |
| S9 | One copy of the sounding panels for the whole dimension, for 10 ticks | 217 µs/tick (live) | not measured apart; at most one copy every 10 ticks |
| S3 | Rider collision on plain numbers, with no temporary objects. Compared with the old code on 6,000,000 random and edge cases: identical | 100 moving cars with a passenger each: about 700 µs/tick, 565 of it collision | about 480, 324 |
| C1 | Button faces in Forge's shared batch | 400 faces 0.48 ms a frame | 0.19 |

Trying S2 without the schedule (visiting each elevator, and returning at once if nothing was due) only
took 350 to about 310: reaching the elevator is what costs.

**What S7 and S8 ask of new code:** anything `update` counts down or waits for belongs in `isQuiet()`,
a periodic check has to run at a multiple of `QUIET_INTERVAL`, and a change to anything `write` saves
has to go through `markChanged()` or `wake()`, or the save keeps the old value. The `commands` scenario
checks one such change.

The 217 µs for S9 was not the usual state of that server: twelve panels were stuck in alarm. With those
reset, and still without these fixes, the copy no longer showed in a 30 s sample. S9 therefore matters
during a real alarm, and a live comparison has to start from samples taken after the reset.

**Live baseline to compare this release against** (ten samples of 28 s, 16,209 busy samples, no alarm,
2 players, 312 controllers and 1,252 door blocks loaded, release 2026.12.06):

| Where | ms/tick |
|---|---|
| Elevator tick handler, everything below included | 1.72 (1.31 to 2.40 between samples, standard deviation 0.29) |
| ... `ElevatorGroup.update` | 1.34 |
| ... `getCabinOccupancy` | 0.41 |
| ... `updateComparatorFloor` | 0.065 |
| Door blocks, all of it `readDoorwayPower` | 0.086 |

These are the share of busy samples times the time the server is awake in each 50 ms. The table at the
top of this round used the mean tick instead, which reads about a quarter low: by this method its 1,283 µs
is also 1.72 ms. Do not compare one table with the other. Compare saves per save, since how often the
server saves is changing.

## Third round, 2026-12-28

The live samples of release 2026.12.23 (10 rounds of 28 s, 2 players, same method as the baseline
above): the elevator tick handler went from 1.72 to 0.24 ms/tick, but **door blocks went from about 0.09
to about 0.49**, or from about 0.07 to 0.33 us a door, with about 1,500 loaded. Nearly all of it was in
`ElevatorDoorBlockEntity.update` itself, which that release had not changed.

| ID | What | Before | After |
|---|---|---|---|
| S10 | A door with nothing to do returns after comparing one number, `ElevatorGroupCapability.getDoorVersion()`, and never reaches for its elevator | about 85 us/tick for 1,632 doors | about 42 |

Medians of 16 or 17 periods of 40 ticks each, old and new behaviour taking turns in one session of the
`city` scene, with 128 MB of other memory walked every tick to empty the processor's caches. The cost
of the timer, 23.5 ns a door, is taken off.

The `city` scenario's own door figure does not show it (202 us before, 199 after): timing each block
entity costs the profiler more than an idle door does.

**Why the doors got slower on the live server is not proven.** The obvious explanation is that the
elevators' memory used to be kept in cache by the handler visiting each of them every tick. A third mode
that did so again, with the old door code, took 80 us: too little difference to show it. The server had
also only been up for a few minutes when it was sampled.

**What S10 asks of new code:** anything a shut door has to react to must bump `doorVersion`, and
anything of the door's own that `update` reads and something else changes must clear `idle`. The
`settled_doors` scenario checks the known cases.

Still to do: live samples with this release, from a server that has been up for a while.

## Re-running

```bash
python launch.py start
python run.py <label> performance panel_performance city
python launch.py stop
```

`city` builds its district at x -460..-400, z 340..402, y 118..138 in the server world and clears it
afterwards. If a run is interrupted, clear that box (more than `/fill` takes in one go:
`server_set_blocks` with `mode: fill` does it).

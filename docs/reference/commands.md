# Commands

`/elevator` (also `/movingelevators`) builds and configures elevators by command. It is meant for
builds too big to do by hand, and for anything that builds without a player's hand at all: the
server console, command blocks, scripts and automated builders. It needs permission level 2.

It exists because placing an elevator's parts with `/setblock` or a structure paste sets bare blocks.
None of what placing them as items sets up comes with them: a doorway's other blocks and halves, a
panel's link to its car, a controller's place in its elevator. The result looks right and does
nothing. These commands set all of that up, and `info` reads it back.

Positions accept `~` relative coordinates, as vanilla commands do. Wherever a command asks for a
`<controller>`, give the position of **any one** of the elevator's controllers.

## Building a whole elevator

```
/elevator install <x> <z> <facing> <y>[:<name>]... [size <w> <d> <h>] [offset <s> <d> <h>]
                  [level stand|floor] [name <text>] [doors double|single|none] [callpanels] [replace]
```

!!! warning "What `<y>` is the height of"

    `<y>` is where the stop's **controller** goes. By default that is also the row people **stand
    in**, so the cabin's floor is the block **below** it, at `y - 1`. In a building whose floor
    blocks are at y=76, the stop is `77`.

    To give the height of the floor blocks themselves, add `level floor`. The cabin's floor is then
    at `<y>`, flush with a landing floor at the same height, and people stand at `y + 1`.

    The reply spells it out for every stop:

    ```
      Stop y=77 'Arrivals': cabin floor block at y=76, players stand at y=77, doorway y=77 to 78
    ```

Builds an elevator in one go, in the order that works:

1. **Controllers** at each `<y>` in the column `<x> <z>`, all facing `<facing>`, with each floor
   named if given as `<y>:<name>`, for example `150:Lobby`.
2. **Its name**, if `name` is given. It must be one word here; use `set name` for a longer one.
3. **The cabin**, if `size`, `offset` or `level` is given. See [`cabin`](#cabin). `level floor` is
   a height offset of 0 and `level stand` one of -1; a full `offset` outranks it. The whole request
   is checked before anything is placed. That includes the cabin's height (the one given, or else
   the elevator's own, or 4 for a new one), which is refused if taller than the smallest gap between
   two stops: such a cabin overlaps the next landing's cabin space and the car never moves.
4. **A doorway at every landing.** Double doorways unless `doors single`; none with `doors none`.
   See [`doors`](#doors).
5. **A call panel beside each doorway**, with `callpanels`. It hangs at head height on the wall the
   doorway is cut into, on whichever side has wall. A landing with no wall either side is reported
   and gets none.

```
/elevator install -40 270 north 150:Lobby 158 166:Roof size 4 4 4 offset 0 1 -1 name Main doors double callpanels
```

Running it again is safe. Parts that already exist are reported and left alone. That makes
`install` the way to add floors to an elevator later, too: list every floor, old and new. A cabin
keeps its size, offsets and level unless you give new ones. Doorways already in place do not move
with it.

## The elevator

### `floors`

```
/elevator floors <x> <z> <facing> <y>[:<name>]... [replace]
```

Places a controller at each height in one column, all facing one way. Controllers in one column
facing one way are one elevator. The cabin is built out from the side they face. Each controller
joins its elevator at once, so a following command can use it in the same tick.

A height that already has this elevator's controller is reported and renamed if a name was given. A
controller there facing another way belongs to a different elevator, and is left alone.

If two stops end up closer together than the cabin is tall, the reply warns that the car cannot
move until the cabin is made shorter with [`cabin`](#cabin).

### `cabin`

```
/elevator cabin <controller>                                    (report only)
/elevator cabin <controller> [size <width> <depth> <height>] [offset <side> <depth> <height>]
```

Sets the cabin's size and its offsets from the controllers, to the values given, rather than a step
at a time as the controller screen does. The whole request is checked against the screen's own
limits before anything changes, so a refusal leaves the cabin as it was. The car must be standing
at a landing. The height can be no more than the smallest gap between two of the elevator's stops.

The reply always ends with the cabin's current shape, where it stands at the lowest landing, and
the limits:

```
Cabin: 4 wide, 4 deep, 4 tall; side offset 0, depth offset 1, height offset -1
  At the lowest landing (y=150) it covers x -42 to -39, z 265 to 268, with its floor on y=149
  Limits: width and depth 1 to 11, height 1 to 11, side offset -4 to 3, depth offset 0 to 2, height offset -4 to 3
```

Doorways and panels already in place do not move with the cabin. Reshape it first, then fit them.

### `set`

```
/elevator set <controller> name [text]
/elevator set <controller> speed <blocks per tick>
/elevator set <controller> sound off|standard|modern
/elevator set <controller> music on|off
/elevator set <controller> controls shown|hidden
```

The elevator's own settings, as in its screen. A name is at most 11 characters, and `name` with no
text clears it. Speed runs from `0.1` up to [`maxCabinSpeed`](configuration.md) ÷ 10.

`controls hidden` hides the three buttons on **every** controller of the elevator, and with them
stops those buttons working. The screen's *Hide controls* does the same for one controller at a
time. Call panels, car panels and redstone still work.

### `floor`

```
/elevator floor <controller> name [text]
/elevator floor <controller> color <dye>
```

A landing's name and label colour. The controller given is the one *at that landing*. `name` with no
text clears it. Colours are the dye names: `white`, `light_blue`, `silver` and so on.

### `recall`

```
/elevator recall <controller> <panel x y z>
/elevator recall <controller> off
```

Pairs the elevator to a City Super Mod fire alarm panel, as the
[Elevator Alarm Linker](blocks.md#elevator-alarm-linker) does. When that alarm sounds, the car goes
to the floor of **the controller you give**, and stays there. This is one of the two commands where
it matters which controller you name; `floor` is the other.

The position must hold a fire alarm panel, and be loaded. `off` unpairs the elevator, and releases
the car if it is recalled at the time. See [Fire recall](../guide/service.md#fire-recall).

### `info`

```
/elevator info <controller>
```

Everything about an elevator, for checking a build without walking it:

```
Elevator 'Main Lift' (x=-40 z=270 facing north), 3 floor(s):
  Floor y=150 'Lobby': 1 doorway(s), 2 call panel(s), 3 other fixture(s)
  Floor y=158 'Offices': 1 doorway(s), 1 call panel(s), 1 other fixture(s)
  Floor y=166 'Roof': 1 doorway(s), 0 call panel(s), 0 other fixture(s)
  Bank fixtures listing this elevator: 2 lobby panel(s), 1 bank indicator(s)
Cabin: 4 wide, 4 deep, 4 tall; side offset 0, depth offset 1, height offset -1
  ...
  Car: standing at y=158 'Offices'
  Speed 0.5 blocks per tick, sounds modern, cabin music off
  Controller buttons: hidden on 0 of 3
  Fire recall: returns to y=150 'Lobby' when the panel at -36 151 262 sounds
  Service: normal
  Fixtures are counted in loaded chunks only
```

Fixtures are found among loaded blocks, so a landing in an unloaded chunk shows none. A car panel
is counted at whichever landing the car is at, since it rides along.

## Doorways

Doorways are multi-block: up to four blocks, each of which needs to know which leaf and which half
it is. These commands place the whole doorway and bind it to its car.

### `doors`

```
/elevator doors <controller> [double|single] [replace]
```

Fits a doorway at every landing. Each one goes where a passenger walks in:

- **one block outside the cabin**, on the face opposite the controllers,
- **at the height people stand at**, the row above the cabin's floor,
- **centred across the cabin's width.** A double doorway in a cabin of odd width cannot be centred
  exactly. It sits half a block towards the west or north.

```
Elevator x=-40 z=270 facing north, doorways facing north, 3 landing(s):
  Landing y=150: placed at -41 150 266, -40 150 266, -41 151 266, -40 151 266
  Landing y=158: already has a doorway at -41 158 266, -40 158 266, -41 159 266, -40 159 266
  Landing y=166: minecraft:stone is in the way at -41 166 266
Placed 1 of 3 double doorway(s)
```

A landing that already has a doorway in that spot is left alone. A landing with something in the
way is skipped and named, and the rest still go in.

### `door`

```
/elevator door <x> <y> <z> [double|single] [north|south|east|west] [replace]
```

Places **one** doorway with its bottom block at `<x> <y> <z>`. A double doorway extends one block
sideways from there, and the reply lists every block it took.

Without a direction, the doorway faces away from the cabin it stands beside, so it can go on any
face of a cabin, not only the front. It binds to that car straight away. If no cabin stands directly
beside the position at that height, give the direction yourself. The doorway is then placed unbound,
and binds itself once an elevator landing is built within [`doorLinkRange`](configuration.md) of it,
the same as a hand-placed door.

## Panels and other fixtures

```
/elevator panel <type> <x> <y> <z> [north|south|east|west] [with <controller>]... [replace]
```

Places a fixture and links it, as clicking controllers with the item and then placing it would.
Running it at a fixture of the same type that is already there **re-links** it instead.

| Type | Fixture | Serves |
| --- | --- | --- |
| `call` | Remote Elevator Call Panel | One landing, of one car or several |
| `indicator` | Remote Elevator Indicator | One landing |
| `carpanel` | Elevator Car Panel | One car. Place it inside the cabin |
| `bankcarpanel` | Bank Car Panel | One car. Place it inside the cabin |
| `lobby` | Elevator Bank Lobby Panel | A bank of cars |
| `bankindicator` | Elevator Bank Indicator | A bank of cars |
| `display` | Remote Elevator Display | One landing |
| `button` | Remote Elevator Panel | One landing |

**Which elevators.** Name them with `with <controller>`, once per elevator. Without `with`:

- a single-landing fixture serves the nearest landing at its height, by the same rule a doorway
  uses;
- `lobby` and `bankindicator` serve **every** elevator with a landing at this height whose cabin is
  within [`doorLinkRange`](configuration.md). That suits a lobby, but check the reply's list.

A fixture serves the landing at its own height. An indicator above a doorway or a call panel beside
one finds the same landing the doorway does. As with the items, the elevators of a bank are checked
against each other first: a floor that two cars both have but name differently is refused. An unnamed
car linked into a bank or onto a call panel is given the next free letter.

**Which way it faces.** Panels hang flat on a wall, facing away from it. Without a direction they
face away from the only solid block beside them. Where several sides have one, they face out of the
cabin if they can. Otherwise give the direction, which needs a solid block directly behind it. A
`display` or `button` is a whole block, and faces away from the cabin it stands beside unless told
otherwise.

## Options

| Option | Meaning |
| --- | --- |
| `double`, `single` | A 2x2 Elevator Door or a 1x2 Elevator Door (Narrow). Double unless said |
| `north`, `south`, `east`, `west` | The way a doorway or fixture faces, towards whoever walks up to it |
| `replace` | Clear plain blocks in the way, such as a wall the opening has not been cut into yet. Blocks with block entities are never replaced; that includes the elevator's own controllers and fixtures |

Options can go in any order after the positions.

## Who sees what

Players get the replies in their own language. The server console, command blocks and RCON get
them in English: a dedicated server cannot load this mod's language files, so a translated reply
would otherwise reach them as a bare translation key.

When nothing is done, the command fails. Any tool that runs commands sees the failure as a failed
command, along with the reason.

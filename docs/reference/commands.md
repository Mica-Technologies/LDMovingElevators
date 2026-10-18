# Commands

One command, `/elevator` (also `/movingelevators`), for installing elevator doorways without placing
them by hand. It needs permission level 2: an operator, the server console, a command block, or
anything driving the server through one of those.

Doorways matter here because a doorway is a multi-block. Placing one with `/setblock`, a structure
paste or an automated builder sets one block that has no idea it is part of anything: the other cells,
which leaf is which, and which half is the top are all missing, and the result does not work. These
commands place the whole doorway the way the item does, and bind it to the right car.

Positions accept `~` relative coordinates, as vanilla commands do.

## `/elevator doors`

```
/elevator doors <x> <y> <z> [double|single] [replace]
```

Fits a doorway at **every landing** of an elevator. `<x> <y> <z>` is any one of its controllers.

Each doorway goes where a passenger walks in:

- **one block outside the cabin**, on the face opposite the controllers,
- **at the height people stand at**, the row above the cabin's floor,
- **centred across the cabin's width.** A double doorway in a cabin of odd width cannot be centred
  exactly. It sits half a block towards the west or north.

All of this follows the cabin's current size and offsets, so set those first.

Each landing is reported on its own line:

```
Elevator x=-40 z=270 facing north, doorways facing north, 3 landing(s):
  Landing y=150: placed at -41 150 266, -40 150 266, -41 151 266, -40 151 266
  Landing y=158: already has a doorway at -41 158 266, -40 158 266, -41 159 266, -40 159 266
  Landing y=166: minecraft:stone is in the way at -41 166 266
Placed 1 of 3 double doorway(s)
```

A landing that already has a doorway in that spot is left alone, so the command is safe to run again
after adding floors. A landing with something in the way is skipped and named, and the rest still
go in.

## `/elevator door`

```
/elevator door <x> <y> <z> [double|single] [north|south|east|west] [replace]
```

Places **one** doorway with its bottom block at `<x> <y> <z>`. A double doorway extends one block
sideways from there, and the reply lists every block it took.

Without a direction, the doorway faces away from the cabin it stands beside, so it can go on any
face of a cabin, not only the front. It binds to that car straight away. If no cabin stands directly
beside the position at that height, give the direction yourself. The doorway is then placed unbound,
and binds itself once an elevator landing is built within
[`doorLinkRange`](configuration.md) of it, the same as a hand-placed door.

## Options

| Option | Meaning |
| --- | --- |
| `double` | A 2x2 Elevator Door. The default |
| `single` | A 1x2 Elevator Door (Narrow) |
| `north`, `south`, `east`, `west` | `door` only: the way the doorway faces, towards whoever walks up to it |
| `replace` | Clear solid blocks in the way, such as a wall that the opening has not been cut into yet. Blocks with block entities are never replaced, and that includes the elevator's own controllers and panels |

Options can go in any order.

## Who sees what

Players get the replies in their own language. The server console, command blocks and RCON get
them in English. A dedicated server cannot load this mod's language files, so a translated reply
would otherwise reach them as a bare translation key.

When nothing is placed, the command fails. Any tool that runs commands sees the failure as a failed
command, along with the reason.

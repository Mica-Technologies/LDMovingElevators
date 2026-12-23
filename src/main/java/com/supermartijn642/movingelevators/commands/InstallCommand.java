package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import com.supermartijn642.movingelevators.elevator.ElevatorGroupCapability;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * {@code /elevator install}: a whole elevator in one command -- its controllers, name and cabin, a
 * doorway at every landing and, if asked, a call panel beside each.
 * <p>
 * Nothing here that the other subcommands do not do; this only runs them in the order that works.
 * The cabin has to be shaped before the doorways go in, since they are placed against it, and the
 * call panels after, since they hang beside the doorways.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class InstallCommand {

    private InstallCommand(){
    }

    /**
     * {@code install <x> <z> <facing> <y>[:<name>]... [size <w> <d> <h>] [offset <s> <d> <h>]
     * [level stand|floor] [name <text>] [doors double|single|none] [callpanels] [replace]}
     */
    static void install(ICommandSender sender, World level, Words words) throws CommandException{
        int x = words.coordinate(sender.getPositionVector().x);
        int z = words.coordinate(sender.getPositionVector().z);
        EnumFacing facing = words.horizontal();
        List<ShaftCommands.Floor> floors = new ArrayList<>();
        int[] size = null, offset = null;
        Integer heightOffset = null;
        String name = null;
        Boolean singleDoors = false;
        boolean callPanels = false, replace = false;
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("size"))
                size = new int[]{words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE)};
            else if(word.equalsIgnoreCase("offset"))
                offset = new int[]{words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE)};
            else if(word.equalsIgnoreCase("level"))
                heightOffset = parseLevel(sender, words.next());
            else if(word.equalsIgnoreCase("name"))
                name = words.next();
            else if(word.equalsIgnoreCase("doors"))
                singleDoors = DoorCommands.parseKind(sender, words.next());
            else if(word.equalsIgnoreCase("callpanels"))
                callPanels = true;
            else if(word.equalsIgnoreCase("replace"))
                replace = true;
            else
                floors.add(ShaftCommands.parseFloor(sender, word));
        }
        if(floors.isEmpty())
            throw new WrongUsageException(Replies.usage(sender));
        if(name != null && name.length() > ShaftCommands.MAX_NAME_LENGTH)
            throw Replies.failure(sender, "name_too_long", name, ShaftCommands.MAX_NAME_LENGTH);
        if(callPanels && singleDoors == null)
            throw Replies.failure(sender, "install.callpanels_without_doors");
        // Checked before anything is placed, against the stops the elevator will have once these join
        // any it already has, and the cabin it will have once shaped.
        ElevatorGroupCapability capability = ElevatorGroupCapability.get(level);
        ElevatorGroup existing = capability == null ? null : capability.get(x, z, facing);
        List<Integer> stops = ShaftCommands.stopsOf(existing);
        floors.forEach(floor -> stops.add(floor.y));
        int height = size != null ? size[2] : existing != null ? existing.getCageHeight() : ElevatorGroup.DEFAULT_CAGE_HEIGHT;
        ShaftCommands.checkFitsBetweenStops(sender, stops, height);
        // An explicit offset says where the cabin floor goes on its own. Otherwise 'level' only moves
        // it up or down, and leaves the rest of what an existing elevator was given.
        ElevatorGroup shaped = existing != null ? existing : new ElevatorGroup(level, x, z, facing);
        if(size != null || offset != null || heightOffset != null)
            ShaftCommands.checkCabin(sender, shaped, stops, size, offset);

        ElevatorGroup group = ShaftCommands.placeFloors(sender, level, x, z, facing, floors, replace);
        if(group == null)
            throw Replies.failure(sender, "install.no_elevator");
        if(name != null)
            ShaftCommands.setName(sender, group, name);
        if(size != null || offset != null)
            ShaftCommands.shapeCabin(sender, group, size, offset);
        // After the size, which can pull the side offset in with it.
        if(offset == null && heightOffset != null)
            ShaftCommands.shapeCabin(sender, group, null, new int[]{group.getCageSideOffset(), group.getCageDepthOffset(), heightOffset});
        ShaftCommands.reportCabin(sender, group);
        ShaftCommands.reportStops(sender, group);

        if(singleDoors != null){
            Map<Integer,BlockPos> doorways = DoorCommands.fitDoorways(sender, level, group, singleDoors, replace);
            if(callPanels)
                for(Map.Entry<Integer,BlockPos> doorway : doorways.entrySet())
                    placeCallPanel(sender, level, group, doorway.getKey(), doorway.getValue(), singleDoors ? 1 : 2);
        }
        Replies.message(sender, "install.done", Elevators.describe(group));
    }

    /**
     * What a stop's {@code <y>} is the height of, as the height offset that makes it so: the row people
     * stand in, level with the controller, or the cabin's floor block itself.
     */
    private static int parseLevel(ICommandSender sender, String word) throws CommandException{
        if(word.equalsIgnoreCase("stand"))
            return -1;
        if(word.equalsIgnoreCase("floor"))
            return 0;
        throw Replies.failure(sender, "unknown_option", word);
    }

    /**
     * Hangs a call panel beside a landing's doorway, at head height, on the wall the doorway is cut
     * into: on the high-coordinate side if there is wall there, otherwise the low. A landing with no
     * wall either side -- a doorway standing in the open -- is reported and left without one.
     */
    private static void placeCallPanel(ICommandSender sender, World level, ElevatorGroup group, int floorY, BlockPos origin, int doorWidth){
        BlockPos[] columns = DoorCommands.doorwayColumns(group, origin, doorWidth);
        EnumFacing across = DoorCommands.across(group);
        BlockPos[] walls = {columns[columns.length - 1].offset(across).up(), columns[0].offset(across.getOpposite()).up()};
        for(BlockPos wall : walls){
            BlockPos pos = wall.offset(group.facing);
            if(!FixtureCommands.supported(level, pos, group.facing) || !Elevators.canBuildAt(level, pos, false))
                continue;
            try{
                FixtureCommands.placeFixture(sender, level, FixtureCommands.Kind.CALL, pos, group.facing, Collections.singletonList(group), false);
                return;
            }catch(CommandException ignored){
                // Tried the other side next; the landing is reported below if neither works.
            }
        }
        Replies.message(sender, "install.no_call_panel", Elevators.describeLanding(group, floorY));
    }
}

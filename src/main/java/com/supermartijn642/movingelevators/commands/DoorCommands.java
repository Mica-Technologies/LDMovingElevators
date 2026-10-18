package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsConfig;
import com.supermartijn642.movingelevators.blocks.ElevatorDoorBlockBase;
import com.supermartijn642.movingelevators.blocks.ElevatorDoorBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * {@code /elevator door} and {@code /elevator doors}: doorways placed as the whole multi-block and
 * bound to their car, which {@code /setblock} and structure pastes cannot do -- they set one stray
 * block with no idea it is half of anything.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class DoorCommands {

    private DoorCommands(){
    }

    /** {@code door <x y z> [double|single] [north|south|east|west] [replace]} */
    static void door(ICommandSender sender, World level, Words words) throws CommandException{
        BlockPos origin = words.pos();
        boolean single = false, replace = false;
        EnumFacing facing = null;
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("single") || word.equalsIgnoreCase("double"))
                single = word.equalsIgnoreCase("single");
            else if(word.equalsIgnoreCase("replace"))
                replace = true;
            else if(Words.horizontal(word) != null)
                facing = Words.horizontal(word);
            else
                throw Replies.failure(sender, "unknown_option", word);
        }

        ElevatorDoorBlockEntity.Candidate landing = ElevatorDoorBlockEntity.nearestLanding(level, origin);
        if(facing == null){
            facing = landing == null ? null : Elevators.facingAwayFromCabin(landing.group, landing.y, origin);
            if(facing == null)
                throw Replies.failure(sender, "door.no_facing", MovingElevatorsConfig.doorLinkRange.get());
        }

        ElevatorDoorBlockBase block = block(single);
        BlockPos blocked = landing == null
            ? block.placeDoorway(level, origin, facing, replace, null, null)
            : block.placeDoorway(level, origin, facing, replace, Elevators.landingController(landing.group, landing.y), landing.group.facing);
        if(blocked != null)
            throw Elevators.blocked(sender, level, blocked);

        String cells = Elevators.describe(block.cellsFor(origin, facing));
        if(landing == null)
            Replies.message(sender, "door.placed_unbound", kind(single), cells, facing.getName(), MovingElevatorsConfig.doorLinkRange.get());
        else
            Replies.message(sender, "door.placed", kind(single), cells, facing.getName(), Elevators.describe(landing.group), landing.y);
    }

    /** {@code doors <controller> [double|single] [replace]} */
    static void doors(ICommandSender sender, World level, Words words) throws CommandException{
        ElevatorGroup group = Elevators.group(sender, level, words.pos());
        boolean single = false, replace = false;
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("single") || word.equalsIgnoreCase("double"))
                single = word.equalsIgnoreCase("single");
            else if(word.equalsIgnoreCase("replace"))
                replace = true;
            else if(Words.horizontal(word) != null)
                throw Replies.failure(sender, "doors.facing_given");
            else
                throw Replies.failure(sender, "unknown_option", word);
        }
        fitDoorways(sender, level, group, single, replace);
    }

    /**
     * Fits a doorway at every landing of {@code group}, reporting each landing on its own line.
     *
     * @return the origin of each landing's doorway, by landing, for every landing that has one now --
     * whether placed here or already standing where it belongs
     */
    static Map<Integer,BlockPos> fitDoorways(ICommandSender sender, World level, ElevatorGroup group, boolean single, boolean replace) throws CommandException{
        int doorWidth = single ? 1 : 2;
        if(group.getCageWidth() < doorWidth)
            throw Replies.failure(sender, "doors.too_narrow", group.getCageWidth());

        ElevatorDoorBlockBase block = block(single);
        EnumFacing facing = group.facing;
        Map<Integer,BlockPos> doorways = new LinkedHashMap<>();
        Replies.message(sender, "doors.header", Elevators.describe(group), facing.getName(), group.getFloorCount());
        int placed = 0;
        for(int floor = 0; floor < group.getFloorCount(); floor++){
            int floorY = group.getFloorYLevel(floor);
            BlockPos origin = frontDoorwayOrigin(group, floorY, doorWidth);
            BlockPos[] cells = block.cellsFor(origin, facing);
            if(Arrays.stream(cells).anyMatch(cell -> level.isBlockLoaded(cell) && level.getBlockState(cell).getBlock() instanceof ElevatorDoorBlockBase)){
                Replies.message(sender, "doors.landing_exists", floorY, Elevators.describe(cells));
                doorways.put(floorY, origin);
                continue;
            }
            BlockPos blocked = block.placeDoorway(level, origin, facing, replace, Elevators.landingController(group, floorY), group.facing);
            if(blocked == null){
                placed++;
                doorways.put(floorY, origin);
                Replies.message(sender, "doors.landing_placed", floorY, Elevators.describe(cells));
            }else if(!level.isBlockLoaded(blocked))
                Replies.message(sender, "doors.landing_unloaded", floorY, Elevators.describe(blocked));
            else
                Replies.message(sender, "doors.landing_blocked", floorY, Elevators.blockName(level, blocked), Elevators.describe(blocked));
        }
        Replies.message(sender, "doors.summary", placed, group.getFloorCount(), kind(single));
        return doorways;
    }

    /**
     * Where a landing's doorway goes: one block outside the cabin, on the face opposite the controller
     * -- the face a passenger walks in through -- at the height they walk in at, centred across the
     * cabin's width. With an odd width a double doorway cannot be centred, and sits half a block
     * towards the low-coordinate side.
     */
    static BlockPos frontDoorwayOrigin(ElevatorGroup group, int floorY, int doorWidth){
        BlockPos low = frontLine(group, floorY).offset(across(group), (group.getCageWidth() - doorWidth) / 2);
        // A double doorway's origin is the column its second leaf extends away from, and which end
        // that is depends on the way the doorway faces.
        return extendsTowardsHigh(group) ? low : low.offset(across(group), doorWidth - 1);
    }

    /**
     * The doorway's columns at a landing, lowest coordinate first: for placing what goes beside it,
     * which needs to know where it ends rather than where its origin is.
     */
    static BlockPos[] doorwayColumns(ElevatorGroup group, BlockPos origin, int doorWidth){
        BlockPos low = doorWidth == 1 || extendsTowardsHigh(group) ? origin : origin.offset(across(group).getOpposite(), doorWidth - 1);
        BlockPos[] columns = new BlockPos[doorWidth];
        for(int i = 0; i < doorWidth; i++)
            columns[i] = low.offset(across(group), i);
        return columns;
    }

    /** The low-coordinate end of the row of blocks just outside the cabin's front, at standing height. */
    private static BlockPos frontLine(ElevatorGroup group, int floorY){
        BlockPos anchor = group.getCageAnchorBlockPos(floorY);
        // The cabin floor is its bottom row of blocks; the doorway starts on the row people stand in.
        int y = group.getCabinFloorY(floorY) + 1;
        switch(group.facing){
            case NORTH:
                return new BlockPos(anchor.getX(), y, anchor.getZ() - 1);
            case SOUTH:
                return new BlockPos(anchor.getX(), y, anchor.getZ() + group.getCageSizeZ());
            case WEST:
                return new BlockPos(anchor.getX() - 1, y, anchor.getZ());
            default:
                return new BlockPos(anchor.getX() + group.getCageSizeX(), y, anchor.getZ());
        }
    }

    /** The direction along the cabin's front in which coordinates rise. */
    static EnumFacing across(ElevatorGroup group){
        return group.facing.getAxis() == EnumFacing.Axis.Z ? EnumFacing.EAST : EnumFacing.SOUTH;
    }

    private static boolean extendsTowardsHigh(ElevatorGroup group){
        return group.facing.rotateY().getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
    }

    private static ElevatorDoorBlockBase block(boolean single){
        return single ? MovingElevators.elevator_single_door_block : MovingElevators.elevator_door_block;
    }

    static String kind(boolean single){
        return single ? "single" : "double";
    }

    /** Parses {@code double|single|none}, for {@code install}. Null for none. */
    @Nullable
    static Boolean parseKind(ICommandSender sender, String word) throws CommandException{
        if(word.equalsIgnoreCase("none"))
            return null;
        if(word.equalsIgnoreCase("single") || word.equalsIgnoreCase("double"))
            return word.equalsIgnoreCase("single");
        throw Replies.failure(sender, "unknown_option", word);
    }
}

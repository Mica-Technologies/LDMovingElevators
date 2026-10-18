package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.blocks.ControllerBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;

/**
 * What the {@code /elevator} subcommands share: finding the elevator a position names, deciding
 * whether a block may be built over, and describing things in replies the same way everywhere.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class Elevators {

    private Elevators(){
    }

    /**
     * The controller at {@code pos}, having joined its elevator. A controller placed this tick has
     * not done that yet on its own, and every command that takes one wants the elevator it forms.
     */
    static ControllerBlockEntity controller(ICommandSender sender, World level, BlockPos pos) throws CommandException{
        TileEntity entity = level.isBlockLoaded(pos) ? level.getTileEntity(pos) : null;
        if(!(entity instanceof ControllerBlockEntity))
            throw Replies.failure(sender, "not_controller", describe(pos));
        ControllerBlockEntity controller = (ControllerBlockEntity)entity;
        controller.joinElevator();
        if(controller.getGroup() == null)
            throw Replies.failure(sender, "no_group", describe(pos));
        return controller;
    }

    /** The elevator whose controller is at {@code pos}. */
    static ElevatorGroup group(ICommandSender sender, World level, BlockPos pos) throws CommandException{
        return controller(sender, level, pos).getGroup();
    }

    /** The position a fixture at a landing is bound to: that landing's controller. */
    static BlockPos landingController(ElevatorGroup group, int floorY){
        return new BlockPos(group.x, floorY, group.z);
    }

    /**
     * Whether a command may put something at {@code pos}: it is loaded, and either free to build in or,
     * with {@code replace}, a plain block. Blocks with block entities are never replaced -- they are
     * the elevator's own controllers and fixtures as often as not -- and nor is anything unbreakable.
     */
    static boolean canBuildAt(World level, BlockPos pos, boolean replace){
        if(!level.isBlockLoaded(pos))
            return false;
        IBlockState state = level.getBlockState(pos);
        return state.getBlock().isReplaceable(level, pos)
            || (replace && !state.getBlock().hasTileEntity(state) && state.getBlockHardness(level, pos) >= 0);
    }

    /** Why {@link #canBuildAt} said no, as a failure to throw. */
    static CommandException blocked(ICommandSender sender, World level, BlockPos pos){
        if(!level.isBlockLoaded(pos))
            return Replies.failure(sender, "unloaded", describe(pos));
        return Replies.failure(sender, "blocked", describe(pos), blockName(level, pos));
    }

    static String blockName(World level, BlockPos pos){
        return String.valueOf(level.getBlockState(pos).getBlock().getRegistryName());
    }

    /**
     * Which way something at {@code pos} faces, given the cabin it stands beside: away from the
     * cabin, towards whoever walks up to it. Null when that is not a single direction -- it stands
     * diagonally off a corner of the cabin, or inside it.
     */
    @Nullable
    static EnumFacing facingAwayFromCabin(ElevatorGroup group, int floorY, BlockPos pos){
        BlockPos anchor = group.getCageAnchorBlockPos(floorY);
        int dx = pos.getX() < anchor.getX() ? -1 : pos.getX() > anchor.getX() + group.getCageSizeX() - 1 ? 1 : 0;
        int dz = pos.getZ() < anchor.getZ() ? -1 : pos.getZ() > anchor.getZ() + group.getCageSizeZ() - 1 ? 1 : 0;
        if((dx == 0) == (dz == 0))
            return null;
        return dx != 0 ? (dx < 0 ? EnumFacing.WEST : EnumFacing.EAST) : (dz < 0 ? EnumFacing.NORTH : EnumFacing.SOUTH);
    }

    static String describe(BlockPos pos){
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    static String describe(BlockPos[] cells){
        StringBuilder builder = new StringBuilder();
        for(BlockPos cell : cells)
            builder.append(builder.length() == 0 ? "" : ", ").append(describe(cell));
        return builder.toString();
    }

    /** An elevator as a person would find it again: by name if it has one, and always by its controller column. */
    static String describe(ElevatorGroup group){
        String column = "x=" + group.x + " z=" + group.z + " facing " + group.facing.getName();
        return group.getName() == null ? column : "'" + group.getName() + "' (" + column + ")";
    }

    /** A landing as a person would find it: its height, and its name when it has one. */
    static String describeLanding(ElevatorGroup group, int floorY){
        int floor = group.getFloorNumber(floorY);
        String name = floor < 0 ? null : group.getFloorDisplayName(floor);
        return name == null ? "y=" + floorY : "y=" + floorY + " '" + name + "'";
    }
}

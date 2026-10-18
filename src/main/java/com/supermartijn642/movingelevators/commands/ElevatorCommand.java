package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsConfig;
import com.supermartijn642.movingelevators.blocks.ControllerBlockEntity;
import com.supermartijn642.movingelevators.blocks.ElevatorDoorBlockBase;
import com.supermartijn642.movingelevators.blocks.ElevatorDoorBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.text.TextComponentString;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * {@code /elevator}: installs elevator doorways by command, as a whole multi-block, bound to the car
 * whose landing they stand at.
 * <p>
 * Placing a doorway from a tool rather than a player's hand -- {@code /setblock}, a structure paste,
 * an automated builder -- sets one block with no idea it is half of anything, so the other cells, the
 * leaf sides and the upper-half flags are all missing. This places them the way the item does, and
 * {@code doors} goes a step further and works out where each landing's doorway belongs from the
 * elevator itself.
 * <p>
 * Created for the Mica Technologies fork.
 */
public class ElevatorCommand extends CommandBase {

    private static final String KEY = "commands.movingelevators.elevator.";
    private static final List<String> OPTIONS = Arrays.asList("double", "single", "north", "south", "east", "west", "replace");

    @Override
    public String getName(){
        return "elevator";
    }

    @Override
    public List<String> getAliases(){
        return Collections.singletonList("movingelevators");
    }

    @Override
    public String getUsage(ICommandSender sender){
        return translatesForItself(sender) ? KEY + "usage" : english(KEY + "usage");
    }

    @Override
    public int getRequiredPermissionLevel(){
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException{
        if(args.length < 4)
            throw new WrongUsageException(this.getUsage(sender));
        BlockPos pos = parseBlockPos(sender, args, 1, false);
        Options options = Options.parse(sender, args, 4);
        World level = sender.getEntityWorld();
        if("door".equals(args[0]))
            this.placeDoor(sender, level, pos, options);
        else if("doors".equals(args[0])){
            if(options.facing != null)
                throw failure(sender, KEY + "doors.facing_given");
            this.placeDoors(sender, level, pos, options);
        }else
            throw new WrongUsageException(this.getUsage(sender));
    }

    /** One doorway with its origin at {@code origin}, facing away from the cabin it serves unless told otherwise. */
    private void placeDoor(ICommandSender sender, World level, BlockPos origin, Options options) throws CommandException{
        ElevatorDoorBlockEntity.Candidate landing = ElevatorDoorBlockEntity.nearestLanding(level, origin);
        EnumFacing facing = options.facing;
        if(facing == null){
            facing = landing == null ? null : facingAwayFromCabin(landing.group, landing.y, origin);
            if(facing == null)
                throw failure(sender, KEY + "door.no_facing", MovingElevatorsConfig.doorLinkRange.get());
        }

        ElevatorDoorBlockBase block = options.block();
        BlockPos blocked = landing == null
            ? block.placeDoorway(level, origin, facing, options.replace, null, null)
            : block.placeDoorway(level, origin, facing, options.replace, new BlockPos(landing.group.x, landing.y, landing.group.z), landing.group.facing);
        if(blocked != null)
            throw blockedException(sender, level, blocked);

        String cells = describe(block.cellsFor(origin, facing));
        if(landing == null)
            message(sender, KEY + "door.placed_unbound", options.kind(), cells, facing.getName(), MovingElevatorsConfig.doorLinkRange.get());
        else
            message(sender, KEY + "door.placed", options.kind(), cells, facing.getName(), describe(landing.group), landing.y);
    }

    /** A doorway at every landing of the elevator {@code controllerPos} belongs to, centred on the cabin's front. */
    private void placeDoors(ICommandSender sender, World level, BlockPos controllerPos, Options options) throws CommandException{
        TileEntity entity = level.isBlockLoaded(controllerPos) ? level.getTileEntity(controllerPos) : null;
        if(!(entity instanceof ControllerBlockEntity))
            throw failure(sender, KEY + "doors.not_controller", describe(controllerPos));
        ElevatorGroup group = ((ControllerBlockEntity)entity).getGroup();
        if(group == null)
            // Controllers join their elevator on their first tick, so one placed this tick has not yet.
            throw failure(sender, KEY + "doors.no_group", describe(controllerPos));
        int doorWidth = options.single ? 1 : 2;
        if(group.getCageWidth() < doorWidth)
            throw failure(sender, KEY + "doors.too_narrow", group.getCageWidth());

        ElevatorDoorBlockBase block = options.block();
        EnumFacing facing = group.facing;
        message(sender, KEY + "doors.header", describe(group), facing.getName(), group.getFloorCount());
        int placed = 0;
        for(int floor = 0; floor < group.getFloorCount(); floor++){
            int floorY = group.getFloorYLevel(floor);
            BlockPos origin = frontDoorwayOrigin(group, floorY, doorWidth);
            BlockPos[] cells = block.cellsFor(origin, facing);
            if(Arrays.stream(cells).anyMatch(cell -> level.isBlockLoaded(cell) && level.getBlockState(cell).getBlock() instanceof ElevatorDoorBlockBase)){
                message(sender, KEY + "doors.landing_exists", floorY, describe(cells));
                continue;
            }
            BlockPos blocked = block.placeDoorway(level, origin, facing, options.replace, new BlockPos(group.x, floorY, group.z), group.facing);
            if(blocked == null){
                placed++;
                message(sender, KEY + "doors.landing_placed", floorY, describe(cells));
            }else if(!level.isBlockLoaded(blocked))
                message(sender, KEY + "doors.landing_unloaded", floorY, describe(blocked));
            else
                message(sender, KEY + "doors.landing_blocked", floorY,
                    String.valueOf(level.getBlockState(blocked).getBlock().getRegistryName()), describe(blocked));
        }
        message(sender, KEY + "doors.summary", placed, group.getFloorCount(), options.kind());
    }

    /**
     * Where a landing's doorway goes: one block outside the cabin, on the face opposite the controller
     * -- the face a passenger walks in through -- at the height they walk in at, centred across the
     * cabin's width. With an odd width a double doorway cannot be centred, and sits half a block
     * towards the low-coordinate side.
     */
    private static BlockPos frontDoorwayOrigin(ElevatorGroup group, int floorY, int doorWidth){
        BlockPos anchor = group.getCageAnchorBlockPos(floorY);
        // The cabin floor is its bottom row of blocks; the doorway starts on the row people stand in.
        int y = group.getCabinFloorY(floorY) + 1;
        BlockPos lowest;
        switch(group.facing){
            case NORTH:
                lowest = new BlockPos(anchor.getX(), y, anchor.getZ() - 1);
                break;
            case SOUTH:
                lowest = new BlockPos(anchor.getX(), y, anchor.getZ() + group.getCageSizeZ());
                break;
            case WEST:
                lowest = new BlockPos(anchor.getX() - 1, y, anchor.getZ());
                break;
            default:
                lowest = new BlockPos(anchor.getX() + group.getCageSizeX(), y, anchor.getZ());
        }
        EnumFacing across = group.facing.getAxis() == EnumFacing.Axis.Z ? EnumFacing.EAST : EnumFacing.SOUTH;
        BlockPos low = lowest.offset(across, (group.getCageWidth() - doorWidth) / 2);
        // A double doorway's origin is the column its second leaf extends away from, and which end
        // that is depends on the way the doorway faces.
        boolean extendsTowardsHigh = group.facing.rotateY().getAxisDirection() == EnumFacing.AxisDirection.POSITIVE;
        return extendsTowardsHigh ? low : low.offset(across, doorWidth - 1);
    }

    /**
     * Which way a doorway at {@code pos} faces, given the cabin it opens onto: away from the cabin,
     * towards whoever walks up to it. Null when that is not a single direction -- the doorway stands
     * diagonally off a corner of the cabin, or inside it.
     */
    @Nullable
    private static EnumFacing facingAwayFromCabin(ElevatorGroup group, int floorY, BlockPos pos){
        BlockPos anchor = group.getCageAnchorBlockPos(floorY);
        int dx = pos.getX() < anchor.getX() ? -1 : pos.getX() > anchor.getX() + group.getCageSizeX() - 1 ? 1 : 0;
        int dz = pos.getZ() < anchor.getZ() ? -1 : pos.getZ() > anchor.getZ() + group.getCageSizeZ() - 1 ? 1 : 0;
        if((dx == 0) == (dz == 0))
            return null;
        return dx != 0 ? (dx < 0 ? EnumFacing.WEST : EnumFacing.EAST) : (dz < 0 ? EnumFacing.NORTH : EnumFacing.SOUTH);
    }

    private static CommandException blockedException(ICommandSender sender, World level, BlockPos blocked){
        if(!level.isBlockLoaded(blocked))
            return failure(sender, KEY + "door.unloaded", describe(blocked));
        return failure(sender, KEY + "door.blocked", describe(blocked), String.valueOf(level.getBlockState(blocked).getBlock().getRegistryName()));
    }

    private static String describe(BlockPos pos){
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }

    private static String describe(BlockPos[] cells){
        StringBuilder builder = new StringBuilder();
        for(BlockPos cell : cells)
            builder.append(builder.length() == 0 ? "" : ", ").append(describe(cell));
        return builder.toString();
    }

    /** An elevator as a person would find it again: by name if it has one, and always by its controller column. */
    private static String describe(ElevatorGroup group){
        String column = "x=" + group.x + " z=" + group.z + " facing " + group.facing.getName();
        return group.getName() == null ? column : "'" + group.getName() + "' (" + column + ")";
    }

    // --- Messages --------------------------------------------------------------------------------

    /**
     * English for the senders that cannot translate: the server console, RCON, command blocks, and
     * with them every automated builder driving the server. A dedicated server only loads the old
     * {@code .lang} files, and this mod's are JSON, so a translatable message reaches the console as
     * its bare key. Players still get a translatable one, rendered in their own language.
     */
    private static boolean translatesForItself(ICommandSender sender){
        return sender instanceof EntityPlayerMP;
    }

    private static void message(ICommandSender sender, String key, Object... args){
        sender.sendMessage(translatesForItself(sender)
            ? new TextComponentTranslation(key, args) : new TextComponentString(english(key, args)));
    }

    private static CommandException failure(ICommandSender sender, String key, Object... args){
        // CommandException translates its message; an English sentence is not a key, and comes
        // through unchanged so long as it carries no arguments of its own.
        return translatesForItself(sender) ? new CommandException(key, args) : new CommandException(english(key, args));
    }

    private static Map<String,String> english;

    private static String english(String key, Object... args){
        if(english == null){
            Map<String,String> loaded = new HashMap<>();
            try(InputStream stream = ElevatorCommand.class.getResourceAsStream("/assets/movingelevators/lang/en_us.json")){
                if(stream != null)
                    for(Map.Entry<String,JsonElement> entry : new JsonParser().parse(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject().entrySet())
                        loaded.put(entry.getKey(), entry.getValue().getAsString());
            }catch(IOException | RuntimeException ignored){
                // Falls back to the key below, which is no worse than the console did before.
            }
            english = loaded;
        }
        String format = english.get(key);
        if(format == null)
            return key;
        try{
            return String.format(format, args);
        }catch(IllegalFormatException e){
            return format;
        }
    }

    @Override
    public List<String> getTabCompletions(MinecraftServer server, ICommandSender sender, String[] args, @Nullable BlockPos targetPos){
        if(args.length == 1)
            return getListOfStringsMatchingLastWord(args, "door", "doors");
        if(args.length <= 4)
            return getTabCompletionCoordinate(args, 1, targetPos);
        return getListOfStringsMatchingLastWord(args, OPTIONS);
    }

    /** The optional words after the coordinates, accepted in any order. */
    private static final class Options {
        boolean single, replace;
        @Nullable
        EnumFacing facing;

        static Options parse(ICommandSender sender, String[] args, int from) throws CommandException{
            Options options = new Options();
            for(int i = from; i < args.length; i++){
                String word = args[i].toLowerCase(java.util.Locale.ROOT);
                if(word.equals("single"))
                    options.single = true;
                else if(word.equals("double"))
                    options.single = false;
                else if(word.equals("replace"))
                    options.replace = true;
                else{
                    EnumFacing facing = EnumFacing.byName(word);
                    if(facing == null || facing.getAxis() == EnumFacing.Axis.Y)
                        throw failure(sender, KEY + "unknown_option", args[i]);
                    options.facing = facing;
                }
            }
            return options;
        }

        ElevatorDoorBlockBase block(){
            return this.single ? MovingElevators.elevator_single_door_block : MovingElevators.elevator_door_block;
        }

        String kind(){
            return this.single ? "single" : "double";
        }
    }
}

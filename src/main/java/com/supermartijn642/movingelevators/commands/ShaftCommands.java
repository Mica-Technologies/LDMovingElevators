package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsConfig;
import com.supermartijn642.movingelevators.blocks.*;
import com.supermartijn642.movingelevators.compat.CsmCompat;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import com.supermartijn642.movingelevators.elevator.ElevatorGroupCapability;
import com.supermartijn642.movingelevators.elevator.ElevatorSoundScheme;
import com.supermartijn642.movingelevators.gui.ElevatorScreen;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

/**
 * The {@code /elevator} subcommands about the elevator itself rather than its fixtures: laying out
 * its controllers, shaping its cabin, its settings, and reading all of that back.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class ShaftCommands {

    /**
     * The longest name the elevator screen accepts, for an elevator or a floor. Inlined from the
     * screen at compile time -- javac copies a constant like this into the caller -- so nothing
     * client-only is loaded on a dedicated server, and the two cannot drift apart.
     */
    static final int MAX_NAME_LENGTH = ElevatorScreen.MAX_NAME_LENGTH;

    private ShaftCommands(){
    }

    // --- info ------------------------------------------------------------------------------------

    /** {@code info <controller>} */
    static void info(ICommandSender sender, World level, Words words) throws CommandException{
        ElevatorGroup group = Elevators.group(sender, level, words.pos());
        if(words.hasNext())
            throw Replies.failure(sender, "unknown_option", words.next());

        Replies.message(sender, "info.header", Elevators.describe(group), group.getFloorCount());

        // Fixtures are found among the loaded block entities, so a landing in an unloaded chunk shows
        // none. The reply says so rather than leave a zero looking like an absence.
        Map<Integer,int[]> perLanding = new TreeMap<>();
        int lobbies = 0, bankIndicators = 0;
        for(TileEntity entity : new ArrayList<>(level.loadedTileEntityList)){
            if(entity instanceof BankLobbyPanelBlockEntity){
                if(((BankLobbyPanelBlockEntity)entity).getGroups().contains(group))
                    lobbies++;
                continue;
            }
            if(entity instanceof BankIndicatorBlockEntity){
                if(((BankIndicatorBlockEntity)entity).getGroups().contains(group))
                    bankIndicators++;
                continue;
            }
            int kind = fixtureKind(entity, group);
            if(kind < 0)
                continue;
            int landing = ElevatorDoorBlockEntity.landingAt(group, entity.getPos().getY());
            perLanding.computeIfAbsent(landing, y -> new int[3])[kind]++;
        }

        for(int floor = 0; floor < group.getFloorCount(); floor++){
            int floorY = group.getFloorYLevel(floor);
            int[] counts = perLanding.getOrDefault(floorY, new int[3]);
            Replies.message(sender, "info.floor", Elevators.describeLanding(group, floorY), counts[0], counts[1], counts[2]);
        }
        int[] stray = perLanding.get(-1);
        if(stray != null)
            Replies.message(sender, "info.stray", stray[0], stray[1] + stray[2]);
        Replies.message(sender, "info.bank", lobbies, bankIndicators);

        reportCabin(sender, group);
        if(group.isMoving())
            Replies.message(sender, "info.car_moving", String.format(Locale.ROOT, "%.1f", group.getCurrentY()),
                group.getTravelDirection() > 0 ? "up" : group.getTravelDirection() < 0 ? "down" : "-");
        else{
            int floor = group.getCabinFloorNumber();
            if(floor < 0)
                Replies.message(sender, "info.car_nowhere");
            else
                Replies.message(sender, "info.car_parked", Elevators.describeLanding(group, group.getFloorYLevel(floor)));
        }
        Replies.message(sender, "info.settings", group.getTargetSpeed(), soundName(group), group.isCabinMusicEnabled() ? "on" : "off");
        int hidden = 0;
        for(int floor = 0; floor < group.getFloorCount(); floor++){
            ControllerBlockEntity controller = group.getEntityForFloor(floor);
            if(controller != null && controller.areControlsHidden())
                hidden++;
        }
        Replies.message(sender, "info.controls", hidden, group.getFloorCount());
        if(group.getAlarmPanelPos() == null)
            Replies.message(sender, "info.recall_none");
        else
            Replies.message(sender, "info.recall", Elevators.describeLanding(group, group.getRecallFloorY()), Elevators.describe(group.getAlarmPanelPos()));
        List<String> flags = new ArrayList<>();
        if(group.isEmergencyStopped())
            flags.add("emergency stop");
        if(group.isAlarmRinging())
            flags.add("alarm ringing");
        if(group.isOverloaded())
            flags.add("overloaded");
        Replies.message(sender, "info.service", group.getServiceMode().name().toLowerCase(Locale.ROOT),
            flags.isEmpty() ? "" : ", " + String.join(", ", flags));
        Replies.message(sender, "info.loaded_only");
    }

    /**
     * 0 for a doorway, 1 for a call panel, 2 for any other fixture serving one landing of
     * {@code group}; -1 for anything else. A doorway counts once, by its bottom block on the side its
     * origin is, however many blocks it has.
     */
    private static int fixtureKind(TileEntity entity, ElevatorGroup group){
        if(entity instanceof ElevatorDoorBlockEntity){
            ElevatorDoorBlockEntity door = (ElevatorDoorBlockEntity)entity;
            if(door.isTop() || door.getGroup() != group)
                return -1;
            IBlockState state = entity.getWorld().getBlockState(entity.getPos());
            return state.getBlock() instanceof ElevatorDoorBlock && state.getValue(ElevatorDoorBlock.RIGHT) ? -1 : 0;
        }
        if(entity instanceof RemoteCallPanelBlockEntity)
            return ((RemoteCallPanelBlockEntity)entity).getGroups().contains(group) ? 1 : -1;
        if(entity instanceof RemoteBoundBlockEntity)
            return ((RemoteBoundBlockEntity)entity).getGroup() == group ? 2 : -1;
        if(entity instanceof RemoteDisplayBlockEntity)
            return ((RemoteDisplayBlockEntity)entity).getGroup() == group ? 2 : -1;
        if(entity instanceof RemoteControllerBlockEntity)
            return ((RemoteControllerBlockEntity)entity).getGroup() == group ? 2 : -1;
        return -1;
    }

    private static String soundName(ElevatorGroup group){
        return group.areSoundsEnabled() ? group.getSoundScheme().name().toLowerCase(Locale.ROOT) : "off";
    }

    // --- floors ----------------------------------------------------------------------------------

    /** One controller to place: its height, and the floor's name if one was given. */
    static final class Floor {
        final int y;
        @Nullable
        final String name;

        Floor(int y, @Nullable String name){
            this.y = y;
            this.name = name;
        }
    }

    /** {@code floors <x> <z> <facing> <y>[:<name>] ... [replace]} */
    static void floors(ICommandSender sender, World level, Words words) throws CommandException{
        int x = words.coordinate(sender.getPositionVector().x);
        int z = words.coordinate(sender.getPositionVector().z);
        EnumFacing facing = words.horizontal();
        List<Floor> floors = new ArrayList<>();
        boolean replace = false;
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("replace"))
                replace = true;
            else
                floors.add(parseFloor(sender, word));
        }
        if(floors.isEmpty())
            throw new WrongUsageException(Replies.usage(sender));
        ElevatorGroup group = placeFloors(sender, level, x, z, facing, floors, replace);
        // Warned rather than refused: the cabin can only be reshaped once the controllers exist, so
        // this is the moment to say it has to be.
        if(group != null && group.isCabinTallerThanStopGap())
            Replies.message(sender, "floors.cabin_taller_than_gap", group.getCageHeight(), group.getSmallestStopGap());
    }

    /** {@code <y>} or {@code <y>:<name>}. */
    static Floor parseFloor(ICommandSender sender, String word) throws CommandException{
        int colon = word.indexOf(':');
        String number = colon < 0 ? word : word.substring(0, colon);
        String name = colon < 0 ? null : word.substring(colon + 1).trim();
        int y;
        try{
            y = Integer.parseInt(number);
        }catch(NumberFormatException e){
            throw Replies.failure(sender, "unknown_option", word);
        }
        if(y < 0 || y > 255)
            throw Replies.failure(sender, "floors.bad_height", y);
        if(name != null && name.length() > MAX_NAME_LENGTH)
            throw Replies.failure(sender, "name_too_long", name, MAX_NAME_LENGTH);
        return new Floor(y, name == null || name.isEmpty() ? null : name);
    }

    /**
     * Places a controller at each floor, all in one column and facing one way, which is what makes
     * them one elevator. Each joins the elevator immediately, so whatever the caller does next --
     * shaping the cabin, fitting doors -- finds it there.
     *
     * @return the elevator, or null when none of its controllers could be placed
     */
    @Nullable
    static ElevatorGroup placeFloors(ICommandSender sender, World level, int x, int z, EnumFacing facing, List<Floor> floors, boolean replace){
        floors.sort(Comparator.comparingInt(floor -> floor.y));
        Replies.message(sender, "floors.header", x, z, facing.getName(), floors.size());
        int placed = 0;
        IBlockState state = MovingElevators.elevator_block.getDefaultState().withProperty(ControllerBlock.FACING, facing);
        for(Floor floor : floors){
            BlockPos pos = new BlockPos(x, floor.y, z);
            TileEntity existing = level.isBlockLoaded(pos) ? level.getTileEntity(pos) : null;
            if(existing instanceof ControllerBlockEntity){
                ControllerBlockEntity controller = (ControllerBlockEntity)existing;
                if(controller.getFacing() != facing){
                    Replies.message(sender, "floors.other_facing", floor.y, controller.getFacing().getName());
                    continue;
                }
                controller.joinElevator();
                if(floor.name != null)
                    controller.setFloorName(floor.name);
                Replies.message(sender, "floors.exists", describeFloor(floor));
                continue;
            }
            if(!Elevators.canBuildAt(level, pos, replace)){
                if(!level.isBlockLoaded(pos))
                    Replies.message(sender, "floors.unloaded", floor.y);
                else
                    Replies.message(sender, "floors.blocked", floor.y, Elevators.blockName(level, pos));
                continue;
            }
            level.setBlockState(pos, state, 3);
            TileEntity entity = level.getTileEntity(pos);
            if(entity instanceof ControllerBlockEntity){
                ((ControllerBlockEntity)entity).joinElevator();
                if(floor.name != null)
                    ((ControllerBlockEntity)entity).setFloorName(floor.name);
            }
            placed++;
            Replies.message(sender, "floors.placed", describeFloor(floor));
        }
        Replies.message(sender, "floors.summary", placed, floors.size());
        ElevatorGroupCapability capability = ElevatorGroupCapability.get(level);
        return capability == null ? null : capability.get(x, z, facing);
    }

    private static String describeFloor(Floor floor){
        return floor.name == null ? "y=" + floor.y : "y=" + floor.y + " '" + floor.name + "'";
    }

    // --- cabin -----------------------------------------------------------------------------------

    /** {@code cabin <controller> [size <width> <depth> <height>] [offset <side> <depth> <height>]} */
    static void cabin(ICommandSender sender, World level, Words words) throws CommandException{
        ElevatorGroup group = Elevators.group(sender, level, words.pos());
        int[] size = null, offset = null;
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("size"))
                size = new int[]{words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE)};
            else if(word.equalsIgnoreCase("offset"))
                offset = new int[]{words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE), words.integer(Integer.MIN_VALUE, Integer.MAX_VALUE)};
            else
                throw Replies.failure(sender, "unknown_option", word);
        }
        if(size != null || offset != null)
            shapeCabin(sender, group, size, offset);
        reportCabin(sender, group);
    }

    /**
     * Sets the cabin's size and offsets, checking the whole request against the same limits the
     * controller screen enforces before changing anything -- so a refusal never leaves a cabin
     * half-reshaped. Then steps to the target through the screen's own increase and decrease methods,
     * so everything a change has to bring with it happens exactly as it does from the screen.
     *
     * @param size   width, depth and height, or null to leave them
     * @param offset side, depth and height offsets, or null to leave them
     */
    static void shapeCabin(ICommandSender sender, ElevatorGroup group, @Nullable int[] size, @Nullable int[] offset) throws CommandException{
        checkCabin(sender, group, stopsOf(group), size, offset);
        if(size != null){
            step(group::getCageWidth, group::increaseCageWidth, group::decreaseCageWidth, size[0]);
            step(group::getCageDepth, group::increaseCageDepth, group::decreaseCageDepth, size[1]);
            step(group::getCageHeight, group::increaseCageHeight, group::decreaseCageHeight, size[2]);
        }
        if(offset != null){
            step(group::getCageSideOffset, group::increaseCageSideOffset, group::decreaseCageSideOffset, offset[0]);
            step(group::getCageDepthOffset, group::increaseCageDepthOffset, group::decreaseCageDepthOffset, offset[1]);
            step(group::getCageHeightOffset, group::increaseCageHeightOffset, group::decreaseCageHeightOffset, offset[2]);
        }
    }

    /**
     * Refuses a cabin {@code group} could not be given. Separate from {@link #shapeCabin} so that
     * {@code install} can ask before it has placed anything.
     *
     * @param stops the heights the elevator will have, which may be more than it has now
     */
    static void checkCabin(ICommandSender sender, ElevatorGroup group, Collection<Integer> stops, @Nullable int[] size, @Nullable int[] offset) throws CommandException{
        if(group.isMoving())
            throw Replies.failure(sender, "cabin.moving");
        int horizontal = MovingElevatorsConfig.maxCabinHorizontalSize.get(), vertical = MovingElevatorsConfig.maxCabinVerticalSize.get();
        int width = size == null ? group.getCageWidth() : size[0];
        int height = size == null ? group.getCageHeight() : size[2];
        if(size != null){
            check(sender, "width", size[0], 1, horizontal);
            check(sender, "depth", size[1], 1, horizontal);
            check(sender, "height", size[2], 1, vertical);
            checkFitsBetweenStops(sender, stops, size[2]);
        }
        if(offset != null){
            check(sender, "side offset", offset[0], group.getMinCageSideOffset(width), group.getMaxCageSideOffset(width));
            check(sender, "depth offset", offset[1], 0, ElevatorGroup.MAX_CAGE_DEPTH_OFFSET);
            check(sender, "height offset", offset[2], -height, ElevatorGroup.MAX_CAGE_HEIGHT_OFFSET);
        }
    }

    /**
     * Refuses a cabin taller than the gap between two neighbouring stops. Such a cabin overlaps the
     * next landing's cabin space, so the elevator finds it standing at both and never moves it -- see
     * {@link ElevatorGroup#getSmallestStopGap()}.
     */
    static void checkFitsBetweenStops(ICommandSender sender, Collection<Integer> stops, int height) throws CommandException{
        List<Integer> sorted = stops.stream().distinct().sorted().collect(Collectors.toList());
        for(int i = 1; i < sorted.size(); i++){
            int lower = sorted.get(i - 1), upper = sorted.get(i);
            if(upper - lower < height)
                throw Replies.failure(sender, "cabin.taller_than_gap", height, lower, upper, upper - lower);
        }
    }

    /** The heights of an elevator's controllers, lowest first. */
    static List<Integer> stopsOf(@Nullable ElevatorGroup group){
        List<Integer> stops = new ArrayList<>();
        if(group != null)
            for(int floor = 0; floor < group.getFloorCount(); floor++)
                stops.add(group.getFloorYLevel(floor));
        return stops;
    }

    private static void check(ICommandSender sender, String what, int value, int min, int max) throws CommandException{
        if(value < min || value > max)
            throw Replies.failure(sender, "cabin.out_of_range", what, value, min, max);
    }

    /** Steps a value to {@code target}, stopping early if a step is refused rather than looping on it. */
    private static void step(IntSupplier value, Runnable increase, Runnable decrease, int target){
        for(int guard = 0; guard < 64 && value.getAsInt() != target; guard++){
            int before = value.getAsInt();
            (before < target ? increase : decrease).run();
            if(value.getAsInt() == before)
                return;
        }
    }

    static void reportCabin(ICommandSender sender, ElevatorGroup group){
        int floorY = group.getFloorCount() == 0 ? 0 : group.getFloorYLevel(0);
        BlockPos anchor = group.getCageAnchorBlockPos(floorY);
        Replies.message(sender, "cabin.report", group.getCageWidth(), group.getCageDepth(), group.getCageHeight(),
            group.getCageSideOffset(), group.getCageDepthOffset(), group.getCageHeightOffset());
        Replies.message(sender, "cabin.footprint", anchor.getX(), anchor.getZ(),
            anchor.getX() + group.getCageSizeX() - 1, anchor.getZ() + group.getCageSizeZ() - 1, group.getCabinFloorY(floorY), floorY);
        Replies.message(sender, "cabin.limits", MovingElevatorsConfig.maxCabinHorizontalSize.get(),
            Math.min(MovingElevatorsConfig.maxCabinVerticalSize.get(), group.getSmallestStopGap()),
            group.getMinCageSideOffset(), group.getMaxCageSideOffset(), ElevatorGroup.MAX_CAGE_DEPTH_OFFSET,
            group.getMinCageHeightOffset(), ElevatorGroup.MAX_CAGE_HEIGHT_OFFSET);
    }

    /**
     * What each stop's height comes to in blocks. A stop is named by its controller's height, and
     * whether that is the cabin's floor or the row above it depends on the height offset -- which is
     * easily missed until every floor of a building has been built one block out.
     */
    static void reportStops(ICommandSender sender, ElevatorGroup group){
        for(int floorY : stopsOf(group)){
            int floorBlock = group.getCabinFloorY(floorY);
            Replies.message(sender, "cabin.stop", Elevators.describeLanding(group, floorY), floorBlock, floorBlock + 1, floorBlock + 2);
        }
    }

    // --- recall ----------------------------------------------------------------------------------

    /**
     * {@code recall <controller> <panel x y z> | off}: what the alarm linker does. The controller
     * named is the one at the floor the car returns to.
     */
    static void recall(ICommandSender sender, World level, Words words) throws CommandException{
        ControllerBlockEntity controller = Elevators.controller(sender, level, words.pos());
        ElevatorGroup group = controller.getGroup();
        // Unpairing works without City Super Mod: a world that has lost it may still hold the pairing.
        BlockPos panel = words.take("off") ? null : words.pos();
        if(words.hasNext())
            throw Replies.failure(sender, "unknown_option", words.next());
        if(panel == null){
            if(group.getAlarmPanelPos() == null)
                throw Replies.failure(sender, "recall.not_paired", Elevators.describe(group));
            group.setAlarmPanel(null, 0);
            Replies.message(sender, "recall.off", Elevators.describe(group));
            return;
        }
        if(!MovingElevators.CSM_LOADED)
            throw Replies.failure(sender, "recall.no_csm");
        if(!level.isBlockLoaded(panel))
            throw Replies.failure(sender, "recall.unloaded", Elevators.describe(panel));
        // The linker takes whatever is clicked. A typed position deserves a check: a wrong one would
        // only show itself in a fire.
        if(!CsmCompat.isFireAlarmPanel(level, panel))
            throw Replies.failure(sender, "recall.not_a_panel", Elevators.describe(panel), Elevators.blockName(level, panel));
        int floorY = controller.getFloorLevel();
        group.setAlarmPanel(panel, floorY);
        Replies.message(sender, "recall.paired", Elevators.describe(group), Elevators.describeLanding(group, floorY), Elevators.describe(panel));
    }

    // --- set -------------------------------------------------------------------------------------

    /**
     * {@code set <controller> name [text] | speed <blocks per tick> | sound off|standard|modern |
     * music on|off | controls shown|hidden}
     */
    static void set(ICommandSender sender, World level, Words words) throws CommandException{
        ElevatorGroup group = Elevators.group(sender, level, words.pos());
        String setting = words.next().toLowerCase(Locale.ROOT);
        switch(setting){
            case "name":
                setName(sender, group, words.rest());
                break;
            case "speed":
                double max = MovingElevatorsConfig.maxCabinSpeed.get() / 10d;
                // The bounds PacketElevatorSpeed holds the screen's slider to.
                group.setTargetSpeed(words.decimal(0.1, max));
                Replies.message(sender, "set.speed", Elevators.describe(group), group.getTargetSpeed());
                break;
            case "sound":
                setSound(sender, group, words.next());
                break;
            case "music":
                String music = words.next();
                if(!music.equalsIgnoreCase("on") && !music.equalsIgnoreCase("off"))
                    throw Replies.failure(sender, "unknown_option", music);
                group.setCabinMusicEnabled(music.equalsIgnoreCase("on"));
                Replies.message(sender, "set.music", Elevators.describe(group), music.toLowerCase(Locale.ROOT));
                break;
            case "controls":
                setControls(sender, group, words.next());
                break;
            default:
                throw Replies.failure(sender, "set.unknown_setting", setting);
        }
        if(words.hasNext())
            throw Replies.failure(sender, "unknown_option", words.next());
    }

    /** Names the elevator, or clears its name when {@code name} is blank. */
    static void setName(ICommandSender sender, ElevatorGroup group, String name) throws CommandException{
        if(name.trim().length() > MAX_NAME_LENGTH)
            throw Replies.failure(sender, "name_too_long", name.trim(), MAX_NAME_LENGTH);
        group.setName(name);
        if(group.getName() == null)
            Replies.message(sender, "set.name_cleared", Elevators.describe(group));
        else
            Replies.message(sender, "set.name", Elevators.describe(group));
    }

    private static void setSound(ICommandSender sender, ElevatorGroup group, String word) throws CommandException{
        if(word.equalsIgnoreCase("off"))
            group.setSoundsEnabled(false);
        else{
            ElevatorSoundScheme scheme = Arrays.stream(ElevatorSoundScheme.values())
                .filter(candidate -> candidate.name().equalsIgnoreCase(word)).findFirst().orElse(null);
            if(scheme == null)
                throw Replies.failure(sender, "set.unknown_sound", word, soundChoices());
            group.setSoundsEnabled(true);
            group.setSoundScheme(scheme);
        }
        Replies.message(sender, "set.sound", Elevators.describe(group), soundName(group));
    }

    /**
     * Shows or hides the buttons on every one of the elevator's controllers. The screen's switch is per
     * controller; an elevator called from its landing panels wants none of them.
     */
    private static void setControls(ICommandSender sender, ElevatorGroup group, String word) throws CommandException{
        if(!word.equalsIgnoreCase("shown") && !word.equalsIgnoreCase("hidden"))
            throw Replies.failure(sender, "unknown_option", word);
        boolean show = word.equalsIgnoreCase("shown");
        int controllers = 0;
        for(int floor = 0; floor < group.getFloorCount(); floor++){
            ControllerBlockEntity controller = group.getEntityForFloor(floor);
            if(controller == null)
                continue;
            controllers++;
            if(controller.shouldShowButtons() != show)
                controller.setShowButtons(show);
        }
        Replies.message(sender, "set.controls", Elevators.describe(group), show ? "shown" : "hidden", controllers);
    }

    static String soundChoices(){
        return "off, " + Arrays.stream(ElevatorSoundScheme.values()).map(scheme -> scheme.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", "));
    }

    // --- floor -----------------------------------------------------------------------------------

    /** {@code floor <controller> name [text] | color <dye>} */
    static void floor(ICommandSender sender, World level, Words words) throws CommandException{
        ControllerBlockEntity controller = Elevators.controller(sender, level, words.pos());
        ElevatorGroup group = controller.getGroup();
        int floorY = controller.getPos().getY();
        String setting = words.next().toLowerCase(Locale.ROOT);
        if(setting.equals("name")){
            String name = words.rest().trim();
            if(name.length() > MAX_NAME_LENGTH)
                throw Replies.failure(sender, "name_too_long", name, MAX_NAME_LENGTH);
            // Blank clears it, as an emptied name field in the screen does.
            controller.setFloorName(name.isEmpty() ? null : name);
            Replies.message(sender, "floor.name", Elevators.describe(group), Elevators.describeLanding(group, floorY));
        }else if(setting.equals("color") || setting.equals("colour")){
            String word = words.next();
            EnumDyeColor color = Arrays.stream(EnumDyeColor.values())
                .filter(candidate -> candidate.getName().equalsIgnoreCase(word) || candidate.name().equalsIgnoreCase(word))
                .findFirst().orElse(null);
            if(color == null)
                throw Replies.failure(sender, "floor.unknown_color", word,
                    Arrays.stream(EnumDyeColor.values()).map(EnumDyeColor::getName).collect(Collectors.joining(", ")));
            controller.setDisplayLabelColor(color);
            Replies.message(sender, "floor.color", Elevators.describe(group), Elevators.describeLanding(group, floorY), color.getName());
            if(words.hasNext())
                throw Replies.failure(sender, "unknown_option", words.next());
        }else
            throw Replies.failure(sender, "floor.unknown_setting", setting);
    }
}

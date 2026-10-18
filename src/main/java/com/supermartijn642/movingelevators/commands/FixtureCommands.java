package com.supermartijn642.movingelevators.commands;

import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsConfig;
import com.supermartijn642.movingelevators.blocks.*;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import com.supermartijn642.movingelevators.elevator.ElevatorGroupCapability;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import javax.annotation.Nullable;
import java.util.*;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * {@code /elevator panel}: places a fixture and binds it, as right-clicking controllers with the
 * item and then placing it would.
 * <p>
 * Created for the Mica Technologies fork.
 */
final class FixtureCommands {

    /** How many elevators a fixture serves, which decides what its bindings mean. */
    private enum Serves {
        /** One elevator, at the landing the fixture stands at. */
        ONE,
        /** One or more elevators, each at the landing the fixture stands at: the call panel. */
        LANDING,
        /** A bank: the elevators matter, not their controllers' heights. */
        BANK
    }

    enum Kind {
        CALL("call", "a call panel", true, Serves.LANDING, () -> MovingElevators.remote_call_panel_block),
        INDICATOR("indicator", "an indicator", true, Serves.ONE, () -> MovingElevators.remote_indicator_block),
        CARPANEL("carpanel", "a car panel", true, Serves.ONE, () -> MovingElevators.elevator_car_panel_block),
        BANKCARPANEL("bankcarpanel", "a bank car panel", true, Serves.ONE, () -> MovingElevators.bank_car_panel_block),
        LOBBY("lobby", "a bank lobby panel", true, Serves.BANK, () -> MovingElevators.bank_lobby_panel_block),
        BANKINDICATOR("bankindicator", "a bank indicator", true, Serves.BANK, () -> MovingElevators.bank_indicator_block),
        DISPLAY("display", "a remote display", false, Serves.ONE, () -> MovingElevators.remote_display_block),
        BUTTON("button", "a remote panel", false, Serves.ONE, () -> MovingElevators.button_block);

        final String word;
        /** What it is called in replies, with its article: "an indicator". */
        final String label;
        /** Whether it is a plate hung on the block behind it, rather than a whole block. */
        final boolean wall;
        final Serves serves;
        private final Supplier<Block> block;

        Kind(String word, String label, boolean wall, Serves serves, Supplier<Block> block){
            this.word = word;
            this.label = label;
            this.wall = wall;
            this.serves = serves;
            this.block = block;
        }

        Block block(){
            return this.block.get();
        }

        static String words(){
            return Arrays.stream(values()).map(kind -> kind.word).collect(Collectors.joining(", "));
        }
    }

    private FixtureCommands(){
    }

    /** {@code panel <type> <x y z> [north|south|east|west] [with <x y z>]... [replace]} */
    static void panel(ICommandSender sender, World level, Words words) throws CommandException{
        String type = words.next();
        Kind kind = Arrays.stream(Kind.values()).filter(candidate -> candidate.word.equalsIgnoreCase(type)).findFirst().orElse(null);
        if(kind == null)
            throw Replies.failure(sender, "panel.unknown_type", type, Kind.words());
        BlockPos pos = words.pos();
        EnumFacing facing = null;
        boolean replace = false;
        List<ElevatorGroup> groups = new ArrayList<>();
        while(words.hasNext()){
            String word = words.next();
            if(word.equalsIgnoreCase("replace"))
                replace = true;
            else if(word.equalsIgnoreCase("with")){
                ElevatorGroup group = Elevators.group(sender, level, words.pos());
                if(!groups.contains(group))
                    groups.add(group);
            }else if(Words.horizontal(word) != null)
                facing = Words.horizontal(word);
            else
                throw Replies.failure(sender, "unknown_option", word);
        }
        placeFixture(sender, level, kind, pos, facing, groups, replace);
    }

    /**
     * Places a fixture of {@code kind} at {@code pos} and binds it, or rebinds the one already there.
     *
     * @param facing the way it faces, or null to work it out: a plate faces away from the one wall it
     *               could hang on, a block away from the cabin it stands beside
     * @param groups the elevators it should serve, or empty to find them: the nearest landing for a
     *               fixture that serves one, every car with a landing at this height within
     *               {@code doorLinkRange} for a bank fixture
     */
    static void placeFixture(ICommandSender sender, World level, Kind kind, BlockPos pos, @Nullable EnumFacing facing,
                             List<ElevatorGroup> groups, boolean replace) throws CommandException{
        List<BankLobbyPanelBlockEntity.Binding> bindings = bindings(sender, level, kind, pos, groups);
        ElevatorGroup primary = groupOf(level, bindings.get(0));

        if(facing == null)
            facing = kind.wall ? wallFacing(sender, level, pos, primary, bindings.get(0).pos.getY()) : Elevators.facingAwayFromCabin(primary, bindings.get(0).pos.getY(), pos);
        if(facing == null)
            throw Replies.failure(sender, "panel.no_facing");
        if(kind.wall && !supported(level, pos, facing))
            throw Replies.failure(sender, "panel.no_wall", Elevators.describe(pos.offset(facing.getOpposite())), facing.getName());

        Block block = kind.block();
        IBlockState existing = level.isBlockLoaded(pos) ? level.getBlockState(pos) : null;
        boolean rebind = existing != null && existing.getBlock() == block;
        if(!rebind && !Elevators.canBuildAt(level, pos, replace))
            throw Elevators.blocked(sender, level, pos);
        IBlockState state = kind.wall ? block.getDefaultState().withProperty(WallPanelBlock.FACING, facing) : block.getDefaultState();
        if(!rebind || !existing.equals(state))
            level.setBlockState(pos, state, 3);

        TileEntity entity = level.getTileEntity(pos);
        BankLobbyPanelBlockEntity.Binding first = bindings.get(0);
        if(entity instanceof RemoteCallPanelBlockEntity)
            ((RemoteCallPanelBlockEntity)entity).setBindings(bindings);
        else if(entity instanceof RemoteBoundBlockEntity)
            ((RemoteBoundBlockEntity)entity).setValues(first.pos, first.facing);
        else if(entity instanceof BankLobbyPanelBlockEntity)
            ((BankLobbyPanelBlockEntity)entity).setBindings(bindings);
        else if(entity instanceof BankIndicatorBlockEntity)
            ((BankIndicatorBlockEntity)entity).setBindings(bindings);
        else if(entity instanceof RemoteDisplayBlockEntity)
            ((RemoteDisplayBlockEntity)entity).setValues(facing, first.pos, first.facing);
        else if(entity instanceof RemoteControllerBlockEntity)
            ((RemoteControllerBlockEntity)entity).setValues(facing, first.pos, first.facing);

        String served = bindings.stream().map(binding -> {
            ElevatorGroup group = groupOf(level, binding);
            return kind.serves == Serves.BANK ? Elevators.describe(group) : Elevators.describe(group) + " at " + Elevators.describeLanding(group, binding.pos.getY());
        }).collect(Collectors.joining("; "));
        Replies.message(sender, rebind ? "panel.rebound" : "panel.placed", kind.label, Elevators.describe(pos), facing.getName(), served);
    }

    /**
     * What the fixture will be bound to, worked out and checked before anything is placed. For a
     * fixture serving several elevators, they are checked against each other and lettered as the
     * item does when its controllers are clicked: a misaligned bank is refused, and an unnamed car
     * given the next free letter.
     */
    private static List<BankLobbyPanelBlockEntity.Binding> bindings(ICommandSender sender, World level, Kind kind, BlockPos pos, List<ElevatorGroup> groups) throws CommandException{
        int range = MovingElevatorsConfig.doorLinkRange.get();
        if(groups.isEmpty()){
            if(kind.serves == Serves.BANK){
                groups = nearbyCars(level, pos, range);
                if(groups.isEmpty())
                    throw Replies.failure(sender, "panel.no_bank", range, pos.getY());
            }else{
                ElevatorDoorBlockEntity.Candidate nearest = ElevatorDoorBlockEntity.nearestLanding(level, pos);
                if(nearest == null)
                    throw Replies.failure(sender, "panel.no_landing", range, pos.getY());
                groups = Collections.singletonList(nearest.group);
            }
        }
        if(kind.serves == Serves.ONE && groups.size() > 1)
            throw Replies.failure(sender, "panel.one_elevator", kind.word);

        List<BankLobbyPanelBlockEntity.Binding> bindings = new ArrayList<>();
        for(ElevatorGroup group : groups){
            int landing = ElevatorDoorBlockEntity.landingAt(group, pos.getY());
            if(landing == -1){
                if(kind.serves != Serves.BANK)
                    throw Replies.failure(sender, "panel.not_at_landing", Elevators.describe(group), pos.getY());
                // A bank fixture names elevators, not landings; any of the elevator's controllers will do.
                landing = group.getFloorYLevel(0);
            }
            BlockPos controller = Elevators.landingController(group, landing);
            if(groups.size() > 1){
                String misaligned = MultiControllerBlockItem.describeMisalignment(level, bindings, controller, group.facing);
                if(misaligned != null)
                    throw Replies.failure(sender, "panel.misaligned", Elevators.describe(group), misaligned);
            }
            bindings.add(new BankLobbyPanelBlockEntity.Binding(controller, group.facing));
            if(kind.serves != Serves.ONE)
                MultiControllerBlockItem.letterIfUnnamed(level, bindings, controller, group.facing);
        }
        return bindings;
    }

    /**
     * Every elevator with a landing at {@code pos}'s height whose cabin is within {@code range} of it,
     * in a stable order: by name, then by position. What a lobby panel placed in a lobby should
     * serve when nobody says otherwise.
     */
    private static List<ElevatorGroup> nearbyCars(World level, BlockPos pos, int range){
        ElevatorGroupCapability capability = ElevatorGroupCapability.get(level);
        if(capability == null)
            return Collections.emptyList();
        return capability.getGroupsNear(pos.getX(), pos.getZ(), range).stream()
            .filter(group -> group.getFloorCount() > 0)
            .filter(group -> group.horizontalDistanceToCabin(group.getFloorYLevel(0), pos.getX(), pos.getZ()) <= range)
            .filter(group -> ElevatorDoorBlockEntity.landingAt(group, pos.getY()) != -1)
            .sorted(Comparator.comparing((ElevatorGroup group) -> group.getName() == null ? "￿" : group.getName())
                .thenComparingInt(group -> group.x).thenComparingInt(group -> group.z)
                .thenComparingInt(group -> group.facing.getHorizontalIndex()))
            .collect(Collectors.toList());
    }

    private static ElevatorGroup groupOf(World level, BankLobbyPanelBlockEntity.Binding binding){
        return ElevatorGroupCapability.get(level).get(binding.pos.getX(), binding.pos.getZ(), binding.facing);
    }

    /**
     * The way a plate at {@code pos} has to face: away from the only wall beside it. Where there are
     * several walls, the one facing out of the cabin wins, as a call panel beside a doorway would;
     * otherwise there is no telling, and the caller must say.
     */
    @Nullable
    private static EnumFacing wallFacing(ICommandSender sender, World level, BlockPos pos, ElevatorGroup group, int landing) throws CommandException{
        List<EnumFacing> possible = new ArrayList<>();
        for(EnumFacing facing : EnumFacing.HORIZONTALS)
            if(supported(level, pos, facing))
                possible.add(facing);
        if(possible.size() == 1)
            return possible.get(0);
        EnumFacing outward = Elevators.facingAwayFromCabin(group, landing, pos);
        if(outward != null && possible.contains(outward))
            return outward;
        if(possible.isEmpty())
            throw Replies.failure(sender, "panel.no_walls", Elevators.describe(pos));
        throw Replies.failure(sender, "panel.several_walls", Elevators.describe(pos),
            possible.stream().map(EnumFacing::getName).collect(Collectors.joining(", ")));
    }

    /** Whether a plate at {@code pos} facing {@code facing} has something to hang on, by the rule that pops it off otherwise. */
    static boolean supported(World level, BlockPos pos, EnumFacing facing){
        BlockPos support = pos.offset(facing.getOpposite());
        return level.isBlockLoaded(support) && (level.isSideSolid(support, facing) || level.getBlockState(support).isFullCube());
    }
}

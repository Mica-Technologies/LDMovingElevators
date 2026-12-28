package com.supermartijn642.movingelevators.blocks;

import com.supermartijn642.core.block.TickableBlockEntity;
import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.MovingElevatorsConfig;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import com.supermartijn642.movingelevators.elevator.ElevatorGroupCapability;
import com.supermartijn642.movingelevators.elevator.ElevatorSoundScheme;
import com.supermartijn642.core.TextComponents;
import net.minecraft.block.state.IBlockState;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.text.TextFormatting;

import java.util.Set;

/**
 * Decides when a doorway should be open, and holds the dwell that closes it again.
 * <p>
 * The governing rule is that a landing door may only stand open when the cabin is actually parked at
 * its floor. An open door onto an empty shaft is both wrong to look at and a hole to fall down, so
 * the cabin's presence gates everything except the redstone override, which is deliberately absolute
 * -- it is the emergency release.
 * <p>
 * Created for the Mica Technologies fork.
 */
public class ElevatorDoorBlockEntity extends RemoteBoundBlockEntity implements TickableBlockEntity {

    /**
     * Blocks of slack above and below a cabin within which a doorway still counts as standing in it.
     * <p>
     * The landing test used to be a flat two blocks either side of the controller. Searching only
     * downwards was wrong first -- the cabin floor sits below its controller, so a doorway you walk
     * through is not at controller height -- and a fixed window was wrong afterwards, because it was
     * still measured from the controller rather than from the cabin. Raise a cabin's height offset,
     * or make it taller, and the doorway standing in its mouth falls outside two blocks; at that
     * point the door cannot identify its own landing at all, so the cabin is never "here", it never
     * opens by itself, and the car panel's door buttons have nothing listening to them.
     */
    private static final int LANDING_SLACK = 1;

    /**
     * How far outside a cabin a doorway may stand and still adopt the elevator it belongs to, in
     * blocks. Measured from the cabin rather than from the controller behind it, so it means the same
     * thing whatever size the cabin has been set to.
     */
    private static int adoptRange(){
        return MovingElevatorsConfig.doorLinkRange.get();
    }
    /**
     * Ticks between chances to re-check the binding. A door only takes one when the elevators around
     * it may have changed since it last checked; see {@link #adoptionMayHaveChanged}.
     */
    private static final int ADOPT_INTERVAL = 40;

    /** World time of the last open/close request this door acted on, so it reacts once per press. */
    private long lastOpenRequest, lastCloseRequest;
    /** Ticks left before the doors close on their own. */
    /**
     * How long a door blocked at closing time stays open before trying again. A second is long
     * enough to walk through and short enough that the door does not feel stuck once you are clear.
     */
    private static final int OBSTRUCTION_HOLD_TICKS = 20;

    private int openTicks;
    /**
     * Whether this block is the upper half of its doorway.
     * <p>
     * Kept here rather than in the block state on purpose. Inferring it from the block below --
     * "same block, same facing, so I must be the top" -- is ambiguous the moment two doorways are
     * stacked, and 1.12's four bits of metadata cannot hold facing, side, open and half at once. A
     * block entity has no such limit.
     */
    private boolean top;
    /** Whether this door has looked for a landing yet since it was loaded. */
    private boolean adoptTried;

    /**
     * Ticks between safety re-reads of the doorway's redstone power.
     * <p>
     * Mica: power is otherwise only re-read when a neighbour of the doorway changes (see
     * {@link ElevatorDoorBlockBase#neighborChanged}). This catches whatever changes power without a
     * neighbour update -- world edits, structure pastes, other mods' silent block sets -- at a cost
     * of one doorway read per doorway every ten seconds instead of every cell re-reading the whole
     * doorway every tick. It was two seconds, which across a city's doorways was still 2% of the
     * server tick, for a case that neighbour updates already cover nearly always.
     */
    private static final int POWER_REFRESH_INTERVAL = 200;

    /**
     * Server only, never saved: the doorway's cached redstone power, whether it needs re-reading, and
     * the world time it was last read. Starts stale, so a freshly loaded door reads it on its first
     * tick.
     */
    private boolean doorwayPowered, powerStale = true, powerEverRead;
    private long powerReadAt;

    public ElevatorDoorBlockEntity(){
        super(MovingElevators.elevator_door_tile);
    }

    public void setTop(boolean top){
        this.top = top;
        this.dataChanged();
    }

    public boolean isTop(){
        return this.top;
    }

    /**
     * The floor this door serves, taken from where the door itself stands rather than from the
     * controller it was bound to.
     * <p>
     * Binding says <em>which elevator</em>; position says <em>which landing</em>. Inheriting the
     * bound controller's floor -- as the panels do, since they are remotes and may be anywhere --
     * meant every door bound from the same item believed it was on that one floor, so a shaft's
     * worth of doorways all watched a single landing and only one of them ever opened.
     */
    @Override
    public int getFloorLevel(){
        return this.floorLevelIn(this.getGroup());
    }

    /** {@link #getFloorLevel()} for a group already resolved this tick. */
    private int floorLevelIn(ElevatorGroup group){
        if(group != null){
            int landing = this.landingWithin(group);
            if(landing != -1)
                return landing;
        }
        return super.getFloorLevel();
    }

    /**
     * Which of an elevator's landings this doorway stands at, or -1 when it stands at none of them.
     * <p>
     * The whole question a door has to answer about an elevator, asked in one place so that the two
     * things which depend on it -- which floor to watch, and whether this is even the right elevator
     * to be watching -- can never come to different conclusions.
     *
     * @return the y-level of the landing's controller, or -1
     */
    private int landingWithin(ElevatorGroup group){
        return landingAt(group, this.pos.getY());
    }

    /**
     * Mica: {@link #landingWithin}, for any block at height {@code y} -- the rule the
     * {@code /elevator} commands use to give a call panel or an indicator the same landing a doorway
     * beside it would serve.
     *
     * @return the y-level of the landing's controller, or -1
     */
    public static int landingAt(ElevatorGroup group, int y){
        int best = -1, bestDistance = Integer.MAX_VALUE;
        for(int floor = 0; floor < group.getFloorCount(); floor++){
            int floorY = group.getFloorYLevel(floor);
            int distance = landingDistance(group, floorY, y);
            if(distance >= 0 && distance < bestDistance){
                bestDistance = distance;
                best = floorY;
            }
        }
        return best;
    }

    /**
     * How far a block stands from the cabin floor at a landing, or -1 when it is not in that
     * landing's cabin at all.
     * <p>
     * Ranked by the cabin floor rather than merely accepted, so the two halves of a doorway can
     * never pick different landings. With a flat window they could: two landings a cabin's height
     * apart leave a doorway's lower block the same distance from each, and the tie went to whichever
     * floor came first in the list -- so the bottom leaf watched one floor while the top leaf watched
     * the other, and only ever half a door opened.
     * <p>
     * Mica: a block inside a landing's cabin rows always ranks ahead of one that only reaches it
     * through {@link #LANDING_SLACK}. Plain distance did not: with stops a cabin's height apart, the
     * row at the top of the lower cabin is two blocks above its own floor but one block, of slack,
     * below the next cabin's floor -- so the lower landing's head-height call panel and indicator, and
     * the top leaf of its doorway, all chose the landing above.
     *
     * @param floorY y-level of the landing's controller
     * @return the rank, lower is closer, or -1
     */
    private static int landingDistance(ElevatorGroup group, int floorY, int y){
        int distance = y - group.getCabinFloorY(floorY);
        int height = group.getCageSizeY();
        if(distance < -LANDING_SLACK || distance > height - 1 + LANDING_SLACK)
            return -1;
        return distance >= 0 && distance < height ? distance : height + Math.abs(distance);
    }

    /** Ticks a leaf takes to travel its full width. */
    private static final float ANIMATION_SPEED = 1 / 8f;

    /** Client-side only: how far this leaf has slid, and where it was last tick to interpolate from. */
    private float animation, previousAnimation;
    /**
     * Whether the leaf should be open. Kept here rather than in the block state deliberately.
     * <p>
     * Toggling a block state every time the doors move meant a block update, and with it the risk of
     * the block entity being rebuilt underneath the animation -- which is what made closing snap
     * while opening animated: a fresh entity starts at zero, so 0 to 1 looks like opening and 1 to 0
     * becomes 0 to 0. A rebuilt entity also loses the request stamps it uses to tell a new press from
     * one it has already acted on, which leaves a door that will not respond again.
     */
    private boolean open;

    public boolean isOpen(){
        return this.open;
    }

    public float getAnimation(float partialTicks){
        return this.previousAnimation + (this.animation - this.previousAnimation) * partialTicks;
    }

    @Override
    public void update(){
        if(this.world == null)
            return;
        if(this.world.isRemote){
            // The leaf slides towards whatever the block state says, so a door that is already open
            // when it comes into view is drawn open rather than sliding on first sight.
            float target = this.open ? 1 : 0;
            this.previousAnimation = this.animation;
            this.animation += Math.max(-ANIMATION_SPEED, Math.min(ANIMATION_SPEED, target - this.animation));
            return;
        }

        if(this.isIdle())
            return;
        // Read before anything else is, so whatever happens from here on has the door look again.
        ElevatorGroupCapability doors = this.capability();
        int doorVersion = doors == null ? 0 : doors.getDoorVersion();

        // Retried whenever the binding does not describe where this door is actually standing, not
        // only when there is no binding at all. Three ways it can stop describing it: the landing's
        // controller is broken and rebuilt, so the binding names no elevator any more and getGroup()
        // answers null for good; a door item was bound to one elevator by hand and then placed at
        // another's landing, which the binding overrode on the way in; or the cabin was resized,
        // offset or moved to the side of its controller afterwards, so the landing the door used to
        // stand in is no longer where that cabin stops. All three left a door that looked exactly
        // like one that works and was deaf to its own car and to the car panel's door buttons.
        // And a fourth, which the three above never caught because the binding names a real landing
        // at the right height: bound to the car next door. A bank's shafts stand side by side, so a
        // doorway at one shaft's mouth is within link range of the other's cabin too, and an older
        // adoption rule measured to the controller column rather than to the cabin and picked the
        // neighbour. Such a door opened when the wrong car arrived and never for its own, and stayed
        // that way for the life of the world, since nothing ever asked again. So the question is
        // asked periodically of every bound door as well: is there a cabin strictly nearer than the
        // one it is bound to? Strictly, so that two cabins at the same distance never make a door
        // flap between them.
        // Mica: on a per-position phase of the world clock rather than a counter started at load, so
        // a district of doors loaded together does not run the whole check on one tick in forty. An
        // unbound door still looks on its very first tick, since that is a door somebody has just
        // placed and is waiting to see work.
        // Mica: and only when the answer could have changed since this door last asked. Asking every
        // forty ticks regardless, of every elevator in the dimension, cost an eighth of the server
        // tick on a city with a few hundred doorways and elevators -- to re-confirm, almost always,
        // the answer it already had.
        ElevatorGroup group = this.resolveLanding();
        boolean firstLook = group == null && !this.adoptTried;
        if(firstLook || ((this.world.getTotalWorldTime() + this.phase(ADOPT_INTERVAL)) % ADOPT_INTERVAL == 0
            && this.adoptionMayHaveChanged(group))){
            this.adoptTried = true;
            if(group == null || this.boundToFartherCabin(group)){
                this.adoptNearestLanding();
                group = this.resolveLanding();
            }
            this.adoptionChecked(group);
        }

        int floorLevel = this.landingFloorLevel;
        boolean requestPending = false;
        // group.isCabinAt(floorLevel), with the floor's index taken from the cache.
        boolean cabinHere = group != null && !group.isMoving() && this.landingFloorIndex != -1
            && this.landingFloorIndex == group.getCabinFloorNumber();

        if(group != null){
            long openRequest = group.getDoorOpenRequest(floorLevel);
            long closeRequest = group.getDoorCloseRequest(floorLevel);
            // Closing is read first, and cancels any open request it is not older than, so a request
            // still waiting for the cabin cannot re-open the doors on the tick after somebody inside
            // the cabin closed them.
            if(closeRequest > this.lastCloseRequest){
                this.lastCloseRequest = closeRequest;
                this.openTicks = 0;
                if(closeRequest >= openRequest)
                    this.lastOpenRequest = openRequest;
            }
            // Spent only when it is acted on. Spending it regardless -- on the reasoning that the
            // arrival would raise a fresh one -- meant any tick on which the door and the elevator
            // disagreed about the cabin being here swallowed the arrival's request silently, and
            // nothing ever raised another: the car stood out its whole wait with the doors shut and
            // then left. Left pending, that same request opens the doors as soon as the cabin is
            // agreed to be there.
            if(openRequest > this.lastOpenRequest && cabinHere){
                this.lastOpenRequest = openRequest;
                // A bank dispatch asks for a longer hold than the configured default, since whoever
                // called the car is walking to it rather than standing at the doors.
                this.openTicks = Math.max(MovingElevatorsConfig.doorAutoCloseTicks.get(), group.getDoorHoldTicks(floorLevel));
            }
            requestPending = openRequest > this.lastOpenRequest;
        }

        // The cabin leaving shuts the doors immediately -- they must never be left open on a shaft.
        if(!cabinHere)
            this.openTicks = 0;
        else if(this.openTicks > 0)
            this.openTicks--;

        boolean shouldBeOpen = this.isDoorwayPowered() || this.openTicks > 0;
        // A safety edge. Checked only at the moment a door that is open would close, so the entity
        // scan costs nothing while it sits open or shut -- and holding rather than cancelling means
        // stepping clear lets it close a second later instead of leaving it open indefinitely.
        if(this.open && !shouldBeOpen && this.isDoorwayObstructed()){
            this.openTicks = OBSTRUCTION_HOLD_TICKS;
            shouldBeOpen = true;
        }
        this.setOpen(shouldBeOpen);

        // An open request still waiting for the cabin keeps the door looking, since the cabin can turn
        // out to be here without anything announcing it. So does a binding due to be checked again.
        this.idle = doors != null && !this.powerStale && this.openTicks == 0 && !requestPending && !this.adoptionMayHaveChanged(group);
        this.idleDoorVersion = doorVersion;
    }

    /**
     * Mica: whether nothing can have changed since this door last found it had nothing to do, which is
     * nearly every door on nearly every tick. Such a door is shut, or held open by redstone, and stays
     * so until its elevator asks something of it, the elevators themselves change, or its power has to
     * be read again.
     * <p>
     * Deliberately touches nothing of the elevator: see {@link ElevatorGroupCapability#getDoorVersion()}.
     * Anything of the door's own that {@link #update()} depends on has to clear {@link #idle} when it
     * is changed from outside of it.
     */
    private boolean isIdle(){
        return this.idle && this.capabilityWorld == this.world && this.capability.getDoorVersion() == this.idleDoorVersion
            && this.world.getTotalWorldTime() - this.powerReadAt < POWER_REFRESH_INTERVAL;
    }

    /** Server only, never saved: see {@link #isIdle()}. */
    private boolean idle;
    private int idleDoorVersion;

    @Override
    public void setValues(BlockPos controllerPos, net.minecraft.util.EnumFacing controllerFacing){
        this.idle = false;
        super.setValues(controllerPos, controllerFacing);
    }

    /**
     * Redstone applies to the doorway, not to the block that happens to touch the wire. Asking only
     * about this block's own position meant a lever opened whichever leaf it was next to and left the
     * rest shut.
     */
    private boolean isDoorwayObstructed(){
        IBlockState state = this.world.getBlockState(this.pos);
        return state.getBlock() instanceof ElevatorDoorBlockBase
            && ((ElevatorDoorBlockBase)state.getBlock()).isDoorwayObstructed(this.world, this.pos, state);
    }

    /**
     * Whether any block of the doorway is receiving redstone power, from the cache when it is
     * current. See {@link ElevatorDoorBlockBase#neighborChanged} for why it is cached.
     */
    private boolean isDoorwayPowered(){
        long now = this.world.getTotalWorldTime();
        if(this.powerStale || now - this.powerReadAt >= POWER_REFRESH_INTERVAL)
            this.readDoorwayPower(now);
        return this.doorwayPowered;
    }

    /** Marks the cached power as needing a re-read; called when a neighbour of the doorway changes. */
    void markPowerStale(){
        this.powerStale = true;
        this.idle = false;
    }

    /**
     * Reads the doorway's power once and hands the answer to every block of it, so a doorway costs one
     * read per refresh however many blocks it has.
     */
    private void readDoorwayPower(long now){
        IBlockState state = this.world.getBlockState(this.pos);
        if(!(state.getBlock() instanceof ElevatorDoorBlockBase)){
            this.acceptDoorwayPower(false, now);
            return;
        }
        Set<BlockPos> cells = ((ElevatorDoorBlockBase)state.getBlock()).connectedCells(this.world, this.pos, state);
        boolean powered = false;
        for(BlockPos cell : cells){
            if(this.world.isBlockPowered(cell)){
                powered = true;
                break;
            }
        }
        // The first read after loading is backdated by a per-position amount, so a district of doors
        // loaded on the same tick spreads its safety refreshes over the interval instead of all
        // re-reading together every two seconds.
        long stamp = this.powerEverRead ? now : now - this.phase(POWER_REFRESH_INTERVAL);
        for(BlockPos cell : cells){
            TileEntity entity = cell.equals(this.pos) ? this : this.world.getTileEntity(cell);
            if(entity instanceof ElevatorDoorBlockEntity)
                ((ElevatorDoorBlockEntity)entity).acceptDoorwayPower(powered, stamp);
        }
    }

    /**
     * The bound group, with the landing this door stands at and that landing's floor index, as of the
     * last time any of their inputs changed.
     * <p>
     * Mica: resolving these every tick -- a capability lookup and a map read for the group, a scan of
     * its floors for the landing, another for the floor's index -- was most of what a door still cost
     * once its power was cached, multiplied by every block of every doorway. The answer can only
     * change when the binding does, when a group is added, removed or replaced, or when the group's
     * floors or cabin height do, and each of those bumps something checked here.
     */
    private ElevatorGroup resolveLanding(){
        ElevatorGroupCapability capability = this.capability();
        int groupsVersion = capability == null ? -1 : capability.getVersion();
        if(capability == this.landingCapability && groupsVersion == this.landingGroupsVersion
            && this.controllerPos == this.landingControllerPos && this.getControllerFacing() == this.landingControllerFacing
            && (this.landingGroup == null || this.landingGroup.getLayoutVersion() == this.landingLayoutVersion))
            return this.landingGroup;
        ElevatorGroup group = this.getGroup();
        this.landingCapability = capability;
        this.landingGroupsVersion = groupsVersion;
        this.landingControllerPos = this.controllerPos;
        this.landingControllerFacing = this.getControllerFacing();
        this.landingGroup = group;
        this.landingLayoutVersion = group == null ? -1 : group.getLayoutVersion();
        this.landingFloorLevel = this.floorLevelIn(group);
        this.landingFloorIndex = group == null ? -1 : group.getFloorNumber(this.landingFloorLevel);
        return group;
    }

    /**
     * The world's elevator groups. Mica: held rather than fetched every tick, since the lookup goes
     * through Forge's capability dispatcher and was 2% of the server tick across a city's doors on
     * its own. A world's capability is attached when the world is built and never replaced, so it
     * only has to be fetched again if this entity is handed a different world.
     */
    private ElevatorGroupCapability capability(){
        if(this.capabilityWorld != this.world){
            this.capabilityWorld = this.world;
            this.capability = ElevatorGroupCapability.get(this.world);
        }
        return this.capability;
    }

    /** Server only, never saved: the world {@link #capability()} last fetched from, and its answer. */
    private net.minecraft.world.World capabilityWorld;
    private ElevatorGroupCapability capability;

    /**
     * Whether anything the choice of nearest cabin depends on has changed since this door last made
     * it: an elevator added, removed, re-floored, resized or offset anywhere in the dimension, the
     * door's binding changed by something other than the check itself, or the link range configured
     * differently. Always true for a door that has not checked yet, so a freshly loaded door still
     * checks once.
     */
    private boolean adoptionMayHaveChanged(ElevatorGroup group){
        ElevatorGroupCapability capability = this.capability();
        return !this.adoptChecked || group != this.adoptCheckedGroup || adoptRange() != this.adoptCheckedRange
            || (capability == null ? -1 : capability.getGeometryVersion()) != this.adoptCheckedGeometry;
    }

    /** Records what {@link #adoptionMayHaveChanged} compares against. */
    private void adoptionChecked(ElevatorGroup group){
        ElevatorGroupCapability capability = this.capability();
        this.adoptChecked = true;
        this.adoptCheckedGroup = group;
        this.adoptCheckedRange = adoptRange();
        this.adoptCheckedGeometry = capability == null ? -1 : capability.getGeometryVersion();
    }

    /** Server only, never saved: what the binding was last checked against. */
    private boolean adoptChecked;
    private ElevatorGroup adoptCheckedGroup;
    private int adoptCheckedRange, adoptCheckedGeometry;

    /** Server only, never saved: what {@link #resolveLanding()} last worked out, and from what. */
    private ElevatorGroupCapability landingCapability;
    private ElevatorGroup landingGroup;
    private BlockPos landingControllerPos;
    private net.minecraft.util.EnumFacing landingControllerFacing;
    private int landingGroupsVersion, landingLayoutVersion, landingFloorLevel, landingFloorIndex = -1;

    /**
     * A fixed offset in {@code [0, interval)} derived from this block's position, for spreading
     * periodic work over the interval instead of every door doing it on the same tick.
     */
    private int phase(int interval){
        return Math.floorMod(Long.hashCode(this.pos.toLong() * 0x9E3779B97F4A7C15L), interval);
    }

    /**
     * Mica: batched with every other door in view; see {@link ElevatorDoorBlockEntityRenderer}.
     */
    @Override
    @net.minecraftforge.fml.relauncher.SideOnly(net.minecraftforge.fml.relauncher.Side.CLIENT)
    public boolean hasFastRenderer(){
        return true;
    }

    /** Doors give no comparator signal; see {@link RemoteBoundBlockEntity#drivesComparator()}. */
    @Override
    protected boolean drivesComparator(){
        return false;
    }

    private void acceptDoorwayPower(boolean powered, long readAt){
        // One block of a doorway reads the power for all of them, so the others have to be told. Even
        // when it is unchanged: it is also how often a door notices a different configured link range.
        this.idle = false;
        this.doorwayPowered = powered;
        this.powerStale = false;
        this.powerEverRead = true;
        this.powerReadAt = readAt;
    }

    /**
     * Finds the elevator landing this doorway stands at and binds to it.
     * <p>
     * Doors are not remotes. A landing panel can hang anywhere and genuinely needs to be told which
     * elevator it belongs to, but a doorway is physically at a landing -- it can simply look. That
     * removes the need to bind the item before placing it, and with it a whole failure mode: a door
     * whose binding did not survive placement looks identical to a working one and never moves.
     * <p>
     * Cheap despite appearances: it walks only the elevator groups near this door, found through the
     * capability's per-chunk index, rather than scanning blocks.
     */
    private void adoptNearestLanding(){
        Candidate best = this.nearestLanding();
        if(best != null)
            this.setValues(new BlockPos(best.group.x, best.y, best.group.z), best.group.facing);
    }

    /**
     * Whether this doorway is bound to an elevator whose cabin is not the nearest one to it, which is
     * the one way a binding can be wrong while still naming a landing at the right height.
     */
    private boolean boundToFartherCabin(ElevatorGroup bound){
        int landing = this.landingWithin(bound);
        if(landing == -1)
            return true;
        Candidate best = this.nearestLanding();
        if(best == null || best.group == bound)
            return false;
        return best.distance < bound.horizontalDistanceToCabin(landing, this.pos.getX(), this.pos.getZ());
    }

    /** The elevator and landing this doorway would adopt right now, or null when none is in range. */
    public static final class Candidate {
        public final ElevatorGroup group;
        /** The y-level of the landing's controller, and how far the doorway stands from its cabin. */
        public final int y, distance;

        Candidate(ElevatorGroup group, int y, int distance){
            this.group = group;
            this.y = y;
            this.distance = distance;
        }
    }

    private Candidate nearestLanding(){
        return nearestLanding(this.capability(), this.pos);
    }

    /**
     * Mica: the landing a door placed at {@code pos} would adopt, by the same rule a placed door
     * follows -- for the {@code /elevator} commands, which have to know before they place anything.
     */
    @javax.annotation.Nullable
    public static Candidate nearestLanding(net.minecraft.world.World level, BlockPos pos){
        return nearestLanding(ElevatorGroupCapability.get(level), pos);
    }

    private static Candidate nearestLanding(ElevatorGroupCapability capability, BlockPos pos){
        if(capability == null)
            return null;

        ElevatorGroup best = null;
        int bestY = 0, bestDistance = Integer.MAX_VALUE, bestDrop = Integer.MAX_VALUE;
        int range = adoptRange();
        // Mica: only the elevators that could be in range, rather than every one in the dimension.
        for(ElevatorGroup group : capability.getGroupsNear(pos.getX(), pos.getZ(), range)){
            if(group.getFloorCount() == 0)
                continue;
            // Measured from the cabin's mouth rather than from the controller behind it. A doorway
            // is attached to the cabin it opens onto, and the deeper that cabin is the further its
            // doors stand from their own controller -- far enough, in a bank, that the car next
            // door is the nearer of the two, and far enough on its own that a deep cabin's doors
            // fall outside the link range and never attach to anything. Adopting the wrong car of a
            // bank is the worse of the two, because everything else goes on working: the elevator
            // answers calls, the panels light, and only the doors never move.
            // Mica: asked once per elevator rather than once per landing. The cabin stops in the
            // same column at every landing, so the answer cannot differ between them, and an
            // elevator out of range is skipped without looking at its floors at all.
            int distance = group.horizontalDistanceToCabin(group.getFloorYLevel(0), pos.getX(), pos.getZ());
            if(distance > range)
                continue;
            for(int floor = 0; floor < group.getFloorCount(); floor++){
                int y = group.getFloorYLevel(floor);
                int drop = landingDistance(group, y, pos.getY());
                if(drop < 0)
                    continue;
                if(best != null && compareCandidates(distance, drop, group, bestDistance, bestDrop, best) >= 0)
                    continue;
                best = group;
                bestY = y;
                bestDistance = distance;
                bestDrop = drop;
            }
        }

        return best == null ? null : new Candidate(best, bestY, bestDistance);
    }

    /**
     * Nearest cabin wins, then the landing whose floor the door stands closest to, and failing both
     * the elevator that comes first by position.
     * <p>
     * That last clause is the reason this is a comparison rather than a pair of ifs. The elevators
     * come out of a hash map, so a tie used to be settled by iteration order; a bank's shafts are
     * alike enough to tie regularly, and a door that adopts a different car depending on the order a
     * map happened to hand them over is worse than one that is consistently wrong, because it cannot
     * even be reproduced.
     */
    private static int compareCandidates(int distance, int drop, ElevatorGroup group,
                                         int bestDistance, int bestDrop, ElevatorGroup best){
        if(distance != bestDistance)
            return Integer.compare(distance, bestDistance);
        if(drop != bestDrop)
            return Integer.compare(drop, bestDrop);
        if(group.x != best.x)
            return Integer.compare(group.x, best.x);
        if(group.z != best.z)
            return Integer.compare(group.z, best.z);
        return Integer.compare(group.facing.ordinal(), best.facing.ordinal());
    }

    /**
     * Tells a player exactly what this door believes, in order of what has to be true for it to work.
     * Whichever line reads wrong is the failure.
     */
    public void reportStatus(net.minecraft.entity.player.EntityPlayer player){
        ElevatorGroup group = this.getGroup();
        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.header").color(TextFormatting.AQUA).get());

        if(!this.isBound()){
            // The range is passed in rather than written into the message, which said "12 blocks"
            // regardless of what adoptRange() actually was.
            player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.searching",
                TextComponents.number(adoptRange()).get()).color(TextFormatting.YELLOW).get());
            return;
        }
        BlockPos controller = this.getControllerPos();
        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.bound",
            TextComponents.number(controller.getX()).get(), TextComponents.number(controller.getY()).get(),
            TextComponents.number(controller.getZ()).get()).color(TextFormatting.GRAY).get());

        if(group == null){
            player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.no_group").color(TextFormatting.RED).get());
            return;
        }

        int floorLevel = this.getFloorLevel();
        // Whether the door stands in this elevator's cabin at that landing, not merely whether the
        // elevator has a controller at that height. The weaker test could not fail: when no landing
        // matches, getFloorLevel() falls back to the bound controller's own y, which the elevator
        // has a controller at by definition -- so the line that exists to say "you are not at one of
        // this lift's landings" was incapable of ever saying it.
        boolean matched = this.landingWithin(group) != -1;
        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.landing",
            TextComponents.number(this.pos.getY()).get(), TextComponents.number(floorLevel).get())
            .color(matched ? TextFormatting.GRAY : TextFormatting.RED).get());

        boolean cabinHere = group.isCabinAt(floorLevel);
        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.cabin",
            TextComponents.string(Boolean.toString(cabinHere)).get(),
            TextComponents.number(group.getCabinFloorNumber()).get())
            .color(cabinHere ? TextFormatting.GREEN : TextFormatting.YELLOW).get());

        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.half",
            TextComponents.string(Boolean.toString(this.top)).get(),
            TextComponents.number(this.openTicks).get()).color(TextFormatting.GRAY).get());
        player.sendMessage(TextComponents.translation("movingelevators.elevator_door.status.requests",
            TextComponents.string(Boolean.toString(this.open)).get(),
            TextComponents.number(group.getDoorOpenRequest(floorLevel) - this.lastOpenRequest).get(),
            TextComponents.number(group.getDoorCloseRequest(floorLevel) - this.lastCloseRequest).get())
            .color(TextFormatting.GRAY).get());
    }

    private void setOpen(boolean open){
        if(this.open == open)
            return;
        this.open = open;
        if(!this.world.isRemote && this.isDoorwayOrigin())
            this.playDoorSound(open);
        // Syncs to clients so their leaves start sliding, and marks the chunk so collision follows.
        this.dataChanged();
    }

    /**
     * A doorway is up to four blocks with an entity each, all of which open together. Only one of
     * them is allowed to make the noise, or a single door sounds like four.
     */
    private boolean isDoorwayOrigin(){
        if(this.top)
            return false;
        IBlockState state = this.world.getBlockState(this.pos);
        return !(state.getBlock() instanceof ElevatorDoorBlock) || !state.getValue(ElevatorDoorBlock.RIGHT);
    }

    private void playDoorSound(boolean open){
        ElevatorSoundScheme.Moment moment = open ? ElevatorSoundScheme.Moment.DOORS_OPENING : ElevatorSoundScheme.Moment.DOORS_CLOSING;
        Vec3d pos = new Vec3d(this.pos).addVector(0.5, 0.5, 0.5);
        ElevatorGroup group = this.getGroup();
        if(group != null)
            // Through the group, so the controller's sound toggle covers its landing doors too.
            group.playAt(pos, moment);
        else
            // An unbound door still moves under redstone, and should still be heard doing it.
            // There is no elevator to take a scheme from, so it gets the default one.
            ElevatorSoundScheme.STANDARD.play(this.world, pos, moment);
    }

    @Override
    protected NBTTagCompound writeData(){
        NBTTagCompound compound = super.writeData();
        compound.setInteger("openTicks", this.openTicks);
        compound.setBoolean("top", this.top);
        compound.setBoolean("open", this.open);
        return compound;
    }

    @Override
    protected void readData(NBTTagCompound compound){
        super.readData(compound);
        this.idle = false;
        this.openTicks = compound.getInteger("openTicks");
        this.top = compound.getBoolean("top");
        this.open = compound.getBoolean("open");
    }
}

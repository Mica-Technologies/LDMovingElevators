package com.supermartijn642.movingelevators.elevator;

import com.google.common.collect.Multimap;
import com.google.common.collect.MultimapBuilder;
import com.supermartijn642.movingelevators.compat.CsmCompat;
import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.blocks.ControllerBlockEntity;
import com.supermartijn642.movingelevators.packets.PacketAddElevatorGroup;
import com.supermartijn642.movingelevators.packets.PacketRemoveElevatorGroup;
import com.supermartijn642.movingelevators.packets.PacketUpdateElevatorGroups;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.CapabilityInject;
import net.minecraftforge.common.capabilities.CapabilityManager;
import net.minecraftforge.common.capabilities.ICapabilitySerializable;
import net.minecraftforge.event.AttachCapabilitiesEvent;
import net.minecraftforge.event.world.ChunkEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.PlayerEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Created 11/7/2020 by SuperMartijn642
 */
@Mod.EventBusSubscriber
public class ElevatorGroupCapability {

    @CapabilityInject(ElevatorGroupCapability.class)
    public static Capability<ElevatorGroupCapability> CAPABILITY;

    public static void register(){
        CapabilityManager.INSTANCE.register(ElevatorGroupCapability.class, new Capability.IStorage<ElevatorGroupCapability>() {
            public NBTTagCompound writeNBT(Capability<ElevatorGroupCapability> capability, ElevatorGroupCapability instance, EnumFacing side){
                return instance.write();
            }

            public void readNBT(Capability<ElevatorGroupCapability> capability, ElevatorGroupCapability instance, EnumFacing side, NBTBase nbt){
                instance.read((NBTTagCompound)nbt);
            }
        }, () -> null);
    }

    public static ElevatorGroupCapability get(World level){
        return level.getCapability(CAPABILITY, null);
    }

    @SubscribeEvent
    public static void attachCapabilities(AttachCapabilitiesEvent<World> e){
        World level = e.getObject();

        ElevatorGroupCapability capability = new ElevatorGroupCapability(level);
        e.addCapability(new ResourceLocation("movingelevators", "elevator_groups"), new ICapabilitySerializable<NBTBase>() {
            @Override
            public <T> T getCapability(@Nonnull Capability<T> cap, @Nullable EnumFacing side){
                return cap == CAPABILITY ? CAPABILITY.cast(capability) : null;
            }

            @Override
            public boolean hasCapability(Capability<?> capability, EnumFacing facing){
                return capability == CAPABILITY;
            }

            @Override
            public NBTBase serializeNBT(){
                return CAPABILITY.writeNBT(capability, null);
            }

            @Override
            public void deserializeNBT(NBTBase nbt){
                CAPABILITY.readNBT(capability, null, nbt);
            }
        });
    }


    @SubscribeEvent
    public static void onTick(TickEvent.WorldTickEvent e){
        if(e.phase != TickEvent.Phase.END)
            return;

        tickWorldCapability(e.world);
    }

    public static void tickWorldCapability(World level){
        ElevatorGroupCapability capability = level.getCapability(CAPABILITY, null);
        if(capability != null)
            capability.tick();
    }

    @SubscribeEvent
    public static void onJoinWorld(PlayerEvent.PlayerChangedDimensionEvent e){
        sendAllGroups(e.player);
    }

    @SubscribeEvent
    public static void onJoin(PlayerEvent.PlayerLoggedInEvent e){
        sendAllGroups(e.player);
    }

    /**
     * Respawning across dimensions hands the client a brand new, empty world, exactly as logging in
     * or walking through a portal does -- so it needs the same full resend. It was missing, and only
     * stopped mattering because every routine update used to carry the cabin with it; now that they
     * do not, a client arriving mid-trip would have waited out the whole journey with an invisible
     * cabin, since the elevator had already spent its one chance to send that cabin at departure.
     */
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent e){
        sendAllGroups(e.player);
    }

    private static void sendAllGroups(net.minecraft.entity.player.EntityPlayer player){
        if(!(player instanceof EntityPlayerMP))
            return;
        ElevatorGroupCapability groups = player.world.getCapability(CAPABILITY, null);
        if(groups != null)
            MovingElevators.CHANNEL.sendToPlayer((EntityPlayerMP)player, new PacketUpdateElevatorGroups(groups.write(true)));
    }

    @SubscribeEvent
    public static void onLoadChunk(ChunkEvent.Load e){
        // Every other call site null-checks this; the capability is normally always attached, but
        // there is no reason for this one to be the exception.
        ElevatorGroupCapability capability = get(e.getWorld());
        if(capability != null)
            capability.validateGroupsInChunk(e.getChunk());
    }

    private final World level;
    private final Map<ElevatorGroupPosition,ElevatorGroup> groups = new HashMap<>();
    /**
     * Bumped whenever a group is added, removed or replaced, or a controller joins one. Lets a door
     * keep the group it resolved without looking it up again every tick. See {@link #getVersion()}.
     */
    private int version;

    /** @see #version */
    public int getVersion(){
        return this.version;
    }

    /**
     * Mica: bumped whenever a group comes or goes, or any group's floors or cabin footprint change --
     * everything a door's choice of nearest cabin depends on. Doors used to re-ask that question
     * every two seconds against every elevator in the dimension, which on a city-sized server was an
     * eighth of the tick; now they ask only when this has moved since they last did.
     */
    private int geometryVersion;

    /** @see #geometryVersion */
    public int getGeometryVersion(){
        return this.geometryVersion;
    }

    /** @see #geometryVersion */
    void geometryChanged(){
        this.geometryVersion++;
        this.doorsMayReact();
    }

    /**
     * Mica: bumped whenever anything happens to any elevator that a door standing idle could have to
     * react to: its doors are asked to open or close, its floors or cabin change, or it comes, goes or
     * is replaced. An idle door compares this one number and is done, without reaching for its
     * elevator, which it used to do several times over on every tick.
     * <p>
     * One number for the whole dimension rather than one an elevator, since that would have to be
     * fetched just the same. The price is that each such event has every loaded door look once.
     */
    private int doorVersion;

    /** @see #doorVersion */
    public int getDoorVersion(){
        return this.doorVersion;
    }

    /** @see #doorVersion */
    void doorsMayReact(){
        this.doorVersion++;
    }

    /** The groups themselves changed: see {@link #version}. */
    private void groupsChanged(){
        this.version++;
        this.doorsMayReact();
    }

    /**
     * How far, in blocks along either axis, the furthest cell of any cabin stands from its
     * controller's column, as of {@link #cabinReachVersion}. Measured from the groups as they are
     * rather than derived from the config's size limits, which can be lowered under cabins already
     * built larger.
     */
    private int cabinReach, cabinReachVersion = -1;

    private int cabinReach(){
        if(this.cabinReachVersion != this.geometryVersion){
            int reach = 0;
            for(ElevatorGroup group : this.groups.values()){
                BlockPos anchor = group.getCageAnchorBlockPos(0);
                reach = Math.max(reach, Math.max(
                    Math.max(Math.abs(anchor.getX() - group.x), Math.abs(anchor.getX() + group.getCageSizeX() - 1 - group.x)),
                    Math.max(Math.abs(anchor.getZ() - group.z), Math.abs(anchor.getZ() + group.getCageSizeZ() - 1 - group.z))));
            }
            this.cabinReach = reach;
            this.cabinReachVersion = this.geometryVersion;
        }
        return this.cabinReach;
    }

    /**
     * Mica: every group whose cabin might stand within {@code range} blocks of the column at
     * {@code (x, z)}, found through the per-chunk index rather than by walking every group in the
     * dimension. May include groups that turn out to be further away; never leaves out one that is
     * not.
     */
    public Collection<ElevatorGroup> getGroupsNear(int x, int z, int range){
        int radius = range + this.cabinReach();
        int minChunkX = (x - radius) >> 4, maxChunkX = (x + radius) >> 4;
        int minChunkZ = (z - radius) >> 4, maxChunkZ = (z + radius) >> 4;
        // An area wider than there are groups is cheaper to answer by walking the groups.
        if((long)(maxChunkX - minChunkX + 1) * (maxChunkZ - minChunkZ + 1) >= this.groups.size())
            return this.groups.values();
        List<ElevatorGroup> near = new ArrayList<>();
        for(int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++)
            for(int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++)
                near.addAll(this.groupsPerChunk.get(new ChunkPos(chunkX, chunkZ)));
        return near;
    }
    @SuppressWarnings("UnstableApiUsage")
    private final Multimap<ChunkPos,ElevatorGroup> groupsPerChunk = MultimapBuilder.hashKeys().hashSetValues(1).build();

    public ElevatorGroupCapability(World level){
        this.level = level;
    }

    public ElevatorGroup get(int x, int z, EnumFacing facing){
        return this.groups.get(new ElevatorGroupPosition(x, z, facing));
    }

    public void add(ControllerBlockEntity controller){
        ElevatorGroupPosition pos = new ElevatorGroupPosition(controller.getPos(), controller.getFacing());
        ElevatorGroup group = this.groups.computeIfAbsent(pos, p -> {
            this.tickList = null;
            return new ElevatorGroup(this.level, p.x, p.z, p.facing);
        });
        this.groupsPerChunk.put(pos.chunkPos(), group);
        // A group created here is still empty, and becomes a candidate for doors when its first floor
        // is added -- which bumps geometryVersion from inside the group.
        // Mica: the version moves only when a floor is really added. Every controller re-joins on its
        // first tick after each chunk load, and bumping it for that made every loaded door drop its
        // cached landing and look it up again, with nothing changed. A new floor has to bump it,
        // though, not only the group's layout version: a door whose own controller had not joined yet
        // cached no group at all, and has no layout version to watch.
        if(group.add(controller))
            this.groupsChanged();
    }

    public void remove(ControllerBlockEntity controller){
        ElevatorGroupPosition pos = new ElevatorGroupPosition(controller.getPos(), controller.getFacing());
        ElevatorGroup group = this.groups.get(pos);
        // Controllers register on their first tick, so one placed and broken within the same tick
        // never joined a group. add() treats this as nullable via computeIfAbsent; so should this.
        if(group == null)
            return;
        group.remove(controller);
        if(group.getFloorCount() == 0)
            this.removeGroup(pos);
    }

    /** The groups to update, or null when they have changed since it was built. */
    private ElevatorGroup[] tickList;
    /**
     * For each group of {@link #tickList}, {@link #AWAKE} to update it every tick, or else the tick to
     * update it at, modulo {@link ElevatorGroup#UNLOADED_INTERVAL}.
     */
    private byte[] schedule;
    static final byte AWAKE = -1;
    /** The tick each group was last updated at. */
    private int[] updatedAt;
    private int ticks;

    /**
     * Mica: walks its own copy of the groups. An update can load a chunk -- a car setting off or
     * arriving where nobody is looks at the blocks there -- and loading a chunk re-checks the elevators
     * in it, which removes one whose controllers have gone. Removing from the map while walking it
     * stops the server with a ConcurrentModificationException.
     * <p>
     * Mica: leaves quiet elevators alone between their periodic checks, without so much as touching
     * them. A city has thousands, scattered over memory, and fetching each one cost more than anything
     * it then did; the schedule is a few kilobytes in one piece.
     */
    public void tick(){
        this.ticks++;
        if(this.tickList == null)
            this.buildTickList();
        // An update may have the list built anew; this pass finishes the one it started.
        ElevatorGroup[] groups = this.tickList;
        byte[] schedule = this.schedule;
        int[] updatedAt = this.updatedAt;
        int now = this.ticks % ElevatorGroup.UNLOADED_INTERVAL;
        for(int i = 0; i < groups.length; i++){
            if(schedule[i] != AWAKE && schedule[i] != now)
                continue;
            ElevatorGroup group = groups[i];
            // Without floors it was removed earlier in this same pass.
            if(group.getFloorCount() == 0)
                continue;
            int elapsed = this.ticks - updatedAt[i];
            updatedAt[i] = this.ticks;
            group.update(elapsed);
            schedule[i] = group.isQuiet() ? (byte)((this.ticks + group.ticksUntilDue()) % ElevatorGroup.UNLOADED_INTERVAL) : AWAKE;
        }
    }

    private void buildTickList(){
        this.tickList = this.groups.values().toArray(new ElevatorGroup[0]);
        this.schedule = new byte[this.tickList.length];
        this.updatedAt = new int[this.tickList.length];
        for(int i = 0; i < this.tickList.length; i++){
            // All awake to begin with. One that was waiting is a few ticks behind in its own count,
            // which only moves its periodic checks.
            this.schedule[i] = AWAKE;
            this.updatedAt[i] = this.ticks - 1;
            this.tickList[i].setSchedule(this.schedule, i);
        }
    }

    private Set<BlockPos> soundingPanels = Collections.emptySet();
    private int soundingPanelsTick = -SOUNDING_PANELS_INTERVAL;
    /** How long one answer serves, in ticks. Each elevator asks every two seconds, so this adds little. */
    private static final int SOUNDING_PANELS_INTERVAL = 10;

    /**
     * Whether the fire alarm panel at this position is sounding. Only call with City Super Mod installed.
     * <p>
     * Mica: asked once for the whole dimension and shared. City Super Mod answers each question with a
     * fresh copy of its set, and with every elevator of a city asking for itself that was as costly as
     * all of the elevators' overload checks together.
     */
    public boolean isFireAlarmActiveAt(BlockPos panelPos){
        if(this.ticks - this.soundingPanelsTick >= SOUNDING_PANELS_INTERVAL){
            this.soundingPanels = CsmCompat.getSoundingFireAlarmPanels(this.level);
            this.soundingPanelsTick = this.ticks;
        }
        return this.soundingPanels.contains(panelPos);
    }

    public void updateGroup(ElevatorGroup group){
        if(!this.level.isRemote && group != null)
            // The cabin's contents ride along only when they have actually changed, which is when a
            // trip begins. Every other sync -- a lamp lighting, a call queued, a scheme cycled -- is
            // now a few dozen bytes instead of every block in the cabin sent to the whole dimension.
            MovingElevators.CHANNEL.sendToDimension(this.level,
                new PacketAddElevatorGroup(this.writeGroup(group, group.takeCageChanged())));
    }

    private void removeGroup(ElevatorGroupPosition pos){
        ElevatorGroup group = this.groups.remove(pos);
        this.tickList = null;
        this.groupsChanged();
        this.geometryChanged();
        if(group != null){
            this.groupsPerChunk.remove(pos.chunkPos(), group);
            if(!this.level.isRemote)
                MovingElevators.CHANNEL.sendToDimension(this.level, new PacketRemoveElevatorGroup(group));
        }
    }

    /**
     * This should only be called client-side from the {@link PacketRemoveElevatorGroup}
     */
    public void removeGroup(int x, int z, EnumFacing facing){
        if(this.level.isRemote)
            this.removeGroup(new ElevatorGroupPosition(x, z, facing));
    }

    public ElevatorGroup getGroup(ControllerBlockEntity entity){
        return this.groups.get(new ElevatorGroupPosition(entity.getPos().getX(), entity.getPos().getZ(), entity.getFacing()));
    }

    public Collection<ElevatorGroup> getGroups(){
        return this.groups.values();
    }

    public void validateGroupsInChunk(Chunk chunk){
        if(!this.groupsPerChunk.containsKey(chunk.getPos()))
            return;
        for(ElevatorGroup group : new ArrayList<>(this.groupsPerChunk.get(chunk.getPos()))){ // Groups may be removed during validation, hence create a copy of the list
            group.validateControllersExist(chunk);
            // Its checks were spaced out while it was unloaded.
            group.wake();
            if(group.getFloorCount() == 0)
                this.removeGroup(new ElevatorGroupPosition(group.x, group.z, group.facing));
        }
    }

    public NBTTagCompound write(){
        return this.write(false);
    }

    /** @param forClient see {@link ElevatorCage#write(boolean)} */
    public NBTTagCompound write(boolean forClient){
        NBTTagCompound compound = new NBTTagCompound();
        for(Map.Entry<ElevatorGroupPosition,ElevatorGroup> entry : this.groups.entrySet()){
            NBTTagCompound groupTag = new NBTTagCompound();
            groupTag.setTag("group", entry.getValue().write(true, forClient));
            groupTag.setTag("pos", entry.getKey().write());
            compound.setTag(entry.getKey().nbtKey(), groupTag);
        }
        return compound;
    }

    public void read(NBTTagCompound compound){
        this.groups.clear();
        this.tickList = null;
        this.groupsChanged();
        this.geometryChanged();
        // groupsPerChunk is an index over groups, and readGroup() repopulates both -- so it has to
        // be cleared alongside. Leaving it would strand the old ElevatorGroup objects in the index
        // (they are deduped by identity, so the new instances do not displace them). A stranded
        // group shares its live counterpart's (x, z, facing), so if validateGroupsInChunk ever
        // emptied one it would call removeGroup for a position that still holds a live group.
        this.groupsPerChunk.clear();
        for(String key : compound.getKeySet())
            this.readGroup(compound.getCompoundTag(key));
    }

    private NBTTagCompound writeGroup(ElevatorGroup group){
        return this.writeGroup(group, true);
    }

    private NBTTagCompound writeGroup(ElevatorGroup group, boolean includeCage){
        NBTTagCompound tag = new NBTTagCompound();
        tag.setTag("group", group.write(includeCage, true));
        tag.setTag("pos", new ElevatorGroupPosition(group.x, group.z, group.facing).write());
        return tag;
    }

    public void readGroup(NBTTagCompound tag){
        if(tag.hasKey("group") && tag.hasKey("pos")){
            ElevatorGroupPosition pos = ElevatorGroupPosition.read(tag.getCompoundTag("pos"));
            ElevatorGroup group = new ElevatorGroup(this.level, pos.x, pos.z, pos.facing);
            group.read(tag.getCompoundTag("group"));
            // An update that left the cabin out means "unchanged", not "gone". Since reading builds a
            // new group rather than updating the one already here, carrying the cabin across is this
            // method's job -- nothing inside read() can see what it is replacing.
            ElevatorGroup previous = this.groups.get(pos);
            group.inheritCage(previous);
            group.carryRidersFrom(previous);
            this.groups.put(pos, group);
            this.tickList = null;
            this.groupsChanged();
            this.geometryChanged();
            // The multimap has no idea it is holding a replaced group: ElevatorGroup does not define
            // equality, so every read is a distinct object and putting one in is an addition, not an
            // overwrite. Left alone, a client accumulated one dead group per sync packet for the life
            // of the world, each pinning a cabin, and each walked again by every chunk validation.
            if(previous != null)
                this.groupsPerChunk.remove(pos.chunkPos(), previous);
            this.groupsPerChunk.put(pos.chunkPos(), group);
        }
    }

    private static class ElevatorGroupPosition {

        public final int x, z;
        public final EnumFacing facing;

        private ElevatorGroupPosition(int x, int z, EnumFacing facing){
            this.x = x;
            this.z = z;
            this.facing = facing;
        }

        public ElevatorGroupPosition(BlockPos pos, EnumFacing facing){
            this(pos.getX(), pos.getZ(), facing);
        }

        public ChunkPos chunkPos(){
            return new ChunkPos(this.x >> 4, this.z >> 4);
        }

        /**
         * Key for this group's entry in the capability's NBT.
         * <p>
         * Must include the facing. Groups are keyed by {@code (x, z, facing)}, so two controllers in
         * the same column facing different ways -- a shaft serving two sides -- are two distinct
         * groups. Upstream keyed the NBT on {@code x + ";" + z} alone, so the second silently
         * overwrote the first on save.
         * <p>
         * No migration is needed for old saves: {@link #read} iterates whatever keys are present and
         * {@link #readGroup} takes the real position from the nested {@code "pos"} tag, so this key
         * is only ever written, never parsed.
         */
        public String nbtKey(){
            return this.x + ";" + this.z + ";" + this.facing.getHorizontalIndex();
        }

        @Override
        public boolean equals(Object o){
            if(this == o) return true;
            if(o == null || this.getClass() != o.getClass()) return false;

            ElevatorGroupPosition that = (ElevatorGroupPosition)o;

            if(this.x != that.x) return false;
            if(this.z != that.z) return false;
            return this.facing == that.facing;
        }

        @Override
        public int hashCode(){
            int result = this.x;
            result = 31 * result + this.z;
            result = 31 * result + (this.facing != null ? this.facing.hashCode() : 0);
            return result;
        }

        public NBTTagCompound write(){
            NBTTagCompound tag = new NBTTagCompound();
            tag.setInteger("x", this.x);
            tag.setInteger("z", this.z);
            tag.setInteger("facing", this.facing.getHorizontalIndex());
            return tag;
        }

        public static ElevatorGroupPosition read(NBTTagCompound tag){
            return new ElevatorGroupPosition(tag.getInteger("x"), tag.getInteger("z"), EnumFacing.getHorizontal(tag.getInteger("facing")));
        }
    }

}

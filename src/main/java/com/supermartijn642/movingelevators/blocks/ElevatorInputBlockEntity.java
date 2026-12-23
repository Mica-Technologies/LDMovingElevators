package com.supermartijn642.movingelevators.blocks;

import com.supermartijn642.core.block.BaseBlockEntityType;
import com.supermartijn642.core.block.TickableBlockEntity;
import com.supermartijn642.movingelevators.elevator.ElevatorCabinLevel;
import com.supermartijn642.movingelevators.elevator.ElevatorGroup;
import net.minecraft.item.EnumDyeColor;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumFacing;

/**
 * Created 5/5/2020 by SuperMartijn642
 */
public abstract class ElevatorInputBlockEntity extends CamoBlockEntity implements TickableBlockEntity {

    public boolean redstone;
    private boolean lastRedstone;

    public ElevatorInputBlockEntity(BaseBlockEntityType<?> blockEntityType){
        super(blockEntityType);
    }

    @Override
    public void update(){
        if(!this.world.isRemote && this.lastRedstone != this.redstone){
            if(this.redstone && this.hasGroup())
                this.getGroup().onButtonPress(false, false, this.getFloorLevel(), null);
            this.lastRedstone = this.redstone;
            this.markDirty();
        }
    }

    public abstract boolean hasGroup();

    public abstract ElevatorGroup getGroup();

    public abstract String getFloorName();

    public abstract EnumDyeColor getDisplayLabelColor();

    /**
     * @return the y level of the floor of this controller
     */
    public abstract int getFloorLevel();

    public abstract EnumFacing getFacing();

    /**
     * Whether this block's face controls are hidden, and with them disabled.
     * <p>
     * Only the elevator controller offers this; remote panels exist to be pressed.
     */
    public boolean areControlsHidden(){
        return false;
    }

    /**
     * Determines whether the buttons are rendered grayed-out
     */
    public boolean canReceiveInput(){
        return !(this.world instanceof ElevatorCabinLevel) && this.hasGroup();
    }

    public boolean canMoveUp(){
        ElevatorGroup group = this.getGroup();
        return group != null && group.getFloorNumber(this.getFloorLevel()) < group.getFloorCount() - 1;
    }

    public boolean canMoveDown(){
        ElevatorGroup group = this.getGroup();
        return group != null && group.getFloorNumber(this.getFloorLevel()) > 0;
    }

    /** Mica: in {@link #buttonStates()}, the middle button is lit. */
    public static final int BUTTON_INPUT = 1, BUTTON_UP = 2, BUTTON_DOWN = 4;

    /**
     * Mica: {@link #canReceiveInput()}, {@link #canMoveUp()} and {@link #canMoveDown()} together, as
     * {@code BUTTON_*} bits, for the renderer. Asked separately they looked the elevator up three or
     * four times a frame for every controller in view; this looks it up once.
     */
    public int buttonStates(){
        if(this.world instanceof ElevatorCabinLevel)
            return 0;
        ElevatorGroup group = this.usableGroup();
        if(group == null)
            return 0;
        int floor = group.getFloorNumber(this.getFloorLevel());
        return BUTTON_INPUT | (floor < group.getFloorCount() - 1 ? BUTTON_UP : 0) | (floor > 0 ? BUTTON_DOWN : 0);
    }

    /** Mica: the group when {@link #hasGroup()} is true, otherwise null, in one lookup where a subclass can manage it. */
    protected ElevatorGroup usableGroup(){
        return this.hasGroup() ? this.getGroup() : null;
    }

    /** Mica: drawn in the shared batch; see {@link ElevatorInputBlockEntityRenderer}. */
    @Override
    public boolean hasFastRenderer(){
        return true;
    }

    @Override
    protected NBTTagCompound writeData(){
        NBTTagCompound compound = super.writeData();
        compound.setBoolean("redstone", this.lastRedstone);
        return compound;
    }

    @Override
    protected void readData(NBTTagCompound compound){
        super.readData(compound);
        this.redstone = compound.getBoolean("redstone");
        this.lastRedstone = this.redstone;
    }
}

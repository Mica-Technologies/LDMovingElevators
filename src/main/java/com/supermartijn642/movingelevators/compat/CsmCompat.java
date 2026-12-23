package com.supermartijn642.movingelevators.compat;

import com.micatechnologies.minecraft.csm.api.firealarm.CsmFireAlarmQuery;
import com.micatechnologies.minecraft.csm.lifesafety.ItemFireAlarmLinker;
import com.micatechnologies.minecraft.csm.lifesafety.TileEntityFireAlarmControlPanel;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Set;

/**
 * The only place in this mod that names a City Super Mod type.
 * <p>
 * <b>Never reference this class except behind a {@code MovingElevators.CSM_LOADED} check.</b> CSM is a
 * compile-only dependency: it is absent from the runtime classpath, so resolving this class without
 * CSM installed throws {@link NoClassDefFoundError}. Keeping every CSM name inside one class body is
 * what makes that safe -- the JVM does not resolve a class until something actually calls into it --
 * and it is the whole of the guarantee. An import anywhere else compiles perfectly and breaks only at
 * runtime, on the configuration that is never tested. There is a CI check for this.
 * <p>
 * Queried rather than subscribed to, deliberately. Subscribing would mean an {@code @SubscribeEvent}
 * method whose parameter is a CSM class, and Forge resolves handler parameter types when the handler
 * is registered -- so merely registering one would fail without CSM. Polling also survives CSM
 * unregistering a panel on chunk unload without announcing it, which its event stream does.
 * <p>
 * Created for the Mica Technologies fork.
 */
public class CsmCompat {

    private CsmCompat(){
    }

    /**
     * The panel a City Super Mod fire alarm linker currently has selected, or null if the item is not
     * one or has selected nothing.
     * <p>
     * Lets a builder use the tool they are already holding. CSM's linker only knows how to attach
     * CSM's own devices -- an elevator controller falls straight through it -- so this reads the
     * selection and lets this mod do its own half of the job.
     */
    public static BlockPos getLinkerSelection(ItemStack stack){
        if(!(stack.getItem() instanceof ItemFireAlarmLinker))
            return null;
        try{
            // The stack, not the item. CSM kept this selection on the item until the release pinned
            // above, and an item is a singleton -- so on a server every linker in the world shared
            // one selection, and the panel this answered with was whichever player had clicked one
            // last. Reading it per stack is the whole of the fix, and it was CSM's to make; this
            // only has to ask the right question. The catch below still covers an older CSM, which
            // now means one without the stack-taking form.
            return ItemFireAlarmLinker.getSelectedPanel(stack);
        }catch(LinkageError e){
            // Somebody is running an older City Super Mod than this was built against, one without the
            // accessor. Nothing is wrong with their setup and nothing should break: they simply cannot
            // link elevators with CSM's tool, and this mod's own linker still does the job. Caught
            // rather than prevented by a version requirement, because refusing to load over an
            // optional convenience would be a poor trade.
            return null;
        }
    }

    /**
     * Every fire alarm panel sounding in this world, as a copy that later alarms do not change.
     * <p>
     * CSM copies its set for every call, so ask once and share the answer:
     * {@link com.supermartijn642.movingelevators.elevator.ElevatorGroupCapability#isFireAlarmActiveAt}.
     * Later releases can be asked about one panel, but not the one this is built against.
     */
    public static Set<BlockPos> getSoundingFireAlarmPanels(World level){
        return CsmFireAlarmQuery.getActiveFireAlarmPanels(level);
    }

    /** Whether the block at this position is a fire alarm panel, the only thing that can sound one. */
    public static boolean isFireAlarmPanel(World level, BlockPos pos){
        return level.getTileEntity(pos) instanceof TileEntityFireAlarmControlPanel;
    }

}

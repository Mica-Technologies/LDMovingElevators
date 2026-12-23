package com.supermartijn642.movingelevators.elevator;

import com.supermartijn642.movingelevators.MovingElevators;
import com.supermartijn642.movingelevators.packets.PacketOnElevator;
import net.minecraft.block.material.EnumPushReaction;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.math.AxisAlignedBB;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.List;

/**
 * Created 8/6/2021 by SuperMartijn642
 */
public class ElevatorCollisionHandler {

    public static void handleEntityCollisions(World level, AxisAlignedBB bounds, List<AxisAlignedBB> boundingBoxes, Vec3d position, Vec3d motion){
        bounds = bounds.offset(position);
        bounds = new AxisAlignedBB(bounds.minX, bounds.minY + Math.min(0, motion.y), bounds.minZ, bounds.maxX, bounds.maxY + Math.max(0, motion.y), bounds.maxZ);
        bounds = bounds.grow(2);

        List<? extends Entity> entities = level.getEntitiesInAABBexcluding(null, bounds, ElevatorCollisionHandler::canCollideWith);

        for(Entity entity : entities){
            // horizontal collisions
            for(int i = 0; i < boundingBoxes.size(); i++)
                handleHorizontalCollision(entity, boundingBoxes.get(i), position);

            // vertical collisions
            // Mica: the landing's side effects run once per entity, after every box has had its say.
            // The landing test is made against where the entity was last tick, so on the way down
            // every floor block under its feet passed it in turn, and each one fired the fall event,
            // rewrote the fall-damage grace and -- on a rider's client -- sent another packet.
            boolean landed = false;
            for(int i = 0; i < boundingBoxes.size(); i++)
                landed |= handleVerticalCollision(entity, boundingBoxes.get(i), position, motion.y);
            if(landed)
                onLanded(entity);
        }
    }

    /** Taken off every side of an entity's box, so that touching a face does not count as being past it. */
    private static final double MARGIN = 1E-7d;

    // Mica: both of these run for every block of a cabin, for every entity near it, on every tick it
    // moves, and are nearly all of what a moving elevator costs the server. They worked on some
    // fifteen temporary boxes and vectors each time; these are the same comparisons on plain numbers.
    // "old" is where the entity was last tick. Positions are read afresh for each block, because the
    // block before may have moved the entity.

    /**
     * @param shape    one of the cabin's boxes, relative to the cabin
     * @param position where the cabin is
     */
    private static void handleHorizontalCollision(Entity entity, AxisAlignedBB shape, Vec3d position){
        AxisAlignedBB entityBox = entity.getEntityBoundingBox();
        if(!(entityBox.maxY - MARGIN > shape.minY + position.y && entityBox.minY + MARGIN < shape.maxY + position.y))
            return;

        double boxMinX = shape.minX + position.x, boxMaxX = shape.maxX + position.x;
        double boxMinZ = shape.minZ + position.z, boxMaxZ = shape.maxZ + position.z;
        double minX = entityBox.minX + MARGIN, maxX = entityBox.maxX - MARGIN;
        double minZ = entityBox.minZ + MARGIN, maxZ = entityBox.maxZ - MARGIN;
        double motionX = entity.posX - entity.prevPosX, motionZ = entity.posZ - entity.prevPosZ;
        double oldMinX = minX - motionX, oldMaxX = maxX - motionX;
        double oldMinZ = minZ - motionZ, oldMaxZ = maxZ - motionZ;

        if(oldMaxX > boxMinX && oldMinX < boxMaxX){
            if(oldMaxZ < boxMinZ && maxZ > boxMinZ){
                entity.setPosition(entity.posX, entity.posY, boxMinZ - entity.width / 2);
                entity.motionZ = 0;
            }else if(oldMinZ > boxMaxZ && minZ < boxMaxZ){
                entity.setPosition(entity.posX, entity.posY, boxMaxZ + entity.width / 2);
                entity.motionZ = 0;
            }
        }else if(oldMaxZ > boxMinZ && oldMinZ < boxMaxZ){
            if(oldMaxX < boxMinX && maxX > boxMinX){
                entity.setPosition(boxMinX - entity.width / 2, entity.posY, entity.posZ);
                entity.motionX = 0;
            }else if(oldMinX > boxMaxX && minX < boxMaxX){
                entity.setPosition(boxMaxX + entity.width / 2, entity.posY, entity.posZ);
                entity.motionX = 0;
            }
        }
    }

    /**
     * @param shape    one of the cabin's boxes, relative to the cabin
     * @param position where the cabin was last tick
     * @param rise     how far the cabin has moved up since, negative when going down
     * @return whether the entity was set down on top of the box
     */
    private static boolean handleVerticalCollision(Entity entity, AxisAlignedBB shape, Vec3d position, double rise){
        AxisAlignedBB entityBox = entity.getEntityBoundingBox();
        double motionX = entity.posX - entity.prevPosX, motionZ = entity.posZ - entity.prevPosZ;
        if(!(entityBox.maxX - MARGIN - motionX > shape.minX + position.x && entityBox.minX + MARGIN - motionX < shape.maxX + position.x
            && entityBox.maxZ - MARGIN - motionZ > shape.minZ + position.z && entityBox.minZ + MARGIN - motionZ < shape.maxZ + position.z))
            return false;

        double boxMinY = shape.minY + position.y, boxMaxY = shape.maxY + position.y;
        double newBoxMinY = boxMinY + rise, newBoxMaxY = boxMaxY + rise;
        double minY = entityBox.minY + MARGIN, maxY = entityBox.maxY - MARGIN;
        double motionY = entity.posY - entity.prevPosY;
        double oldMinY = minY - motionY, oldMaxY = maxY - motionY;

        if(oldMaxY < boxMinY && maxY > newBoxMinY){
            // Mica: height, not width. setPosition takes the feet, so subtracting the width left
            // anything taller than it was wide with its head inside the cabin's underside -- and
            // the blocks are out of the world while it travels, so nothing pushed it back out
            // until the cabin materialised around it on arrival and evicted it down the shaft.
            entity.setPosition(entity.posX, snapToSurface(newBoxMinY) - entity.height, entity.posZ);
            entity.motionY = 0;
        }else if(oldMinY > boxMaxY && (minY < newBoxMaxY || (!(rise > 0) && canPullEntity(entity) && oldMinY < boxMaxY + 0.1))){
            entity.setPosition(entity.posX, snapToSurface(newBoxMaxY), entity.posZ);
            entity.motionY = 0;

            entity.onGround = true;
            return true;
        }
        return false;
    }

    /**
     * The cabin face an entity is being put against, with floating-point drift taken off.
     * <p>
     * Mica: the cabin's height is advanced by adding its speed every tick, so it arrives at a landing
     * as, say, 169.9999999999995 rather than 170. A rider set down on that is a fraction of a
     * nanometre inside the floor block the landing puts back underneath them, and vanilla collision
     * only holds up an entity whose feet are at or above a block's top -- one already inside it falls
     * straight through. The server then refuses each fall and returns the rider to their last good
     * position, which is the same drifted height, so they bounced in place for as long as the cabin
     * stood there, and dropped down the shaft when it next left. Faces of real blocks lie on a
     * sixteenth-of-a-block grid, so anything within float noise of that grid is put back on it;
     * a cabin genuinely between landings is far further off the grid than this and is left alone.
     */
    private static double snapToSurface(double y){
        double grid = Math.round(y * 16) / 16d;
        return Math.abs(y - grid) < 1E-6 ? grid : y;
    }

    private static void onLanded(Entity entity){
        if(!(entity instanceof EntityLivingBase) || !ElevatorFallDamageHandler.shouldCancelFallDamage((EntityLivingBase)entity))
            entity.fall(entity.fallDistance, 1);
        entity.fallDistance = 0;
        EntityPlayer controllingPlayer = entity instanceof EntityPlayer ? (EntityPlayer)entity :
                entity.getControllingPassenger() instanceof EntityPlayer ? (EntityPlayer)entity.getControllingPassenger() : null;
        if(entity instanceof EntityLivingBase && controllingPlayer != null){
            ElevatorFallDamageHandler.resetElevatorTime((EntityLivingBase)entity);
            if(controllingPlayer.isUser())
                MovingElevators.CHANNEL.sendToServer(new PacketOnElevator());
        }
    }

    private static boolean canCollideWith(Entity entity){
        return !(entity instanceof EntityPlayer && ((EntityPlayer)entity).isSpectator())
            && (entity.canBeCollidedWith() || ridesWithoutBeingCollidable(entity))
            && !entity.isRiding() && entity.getPushReaction() == EnumPushReaction.NORMAL;
    }

    /**
     * Things the cabin should carry that nothing can walk into.
     * <p>
     * canBeCollidedWith asks whether an entity blocks movement, which dropped items and experience do
     * not -- you walk through them. It is the wrong question for a moving floor: the cabin's own blocks
     * leave the world while it travels, so anything the cabin declines to carry falls the length of the
     * shaft. Emptying your inventory in a lift and finding it in the pit is a poor reward for tidying
     * up. Minecarts and boats already ride, because they do block movement.
     */
    private static boolean ridesWithoutBeingCollidable(Entity entity){
        return entity instanceof EntityItem || entity instanceof EntityXPOrb;
    }

    private static boolean canPullEntity(Entity entity){
        return entity.motionY <= 0 && !entity.hasNoGravity();
    }
}

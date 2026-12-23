package com.supermartijn642.movingelevators.blocks;

import com.supermartijn642.core.gui.ScreenUtils;
import com.supermartijn642.core.render.TextureAtlases;
import com.supermartijn642.movingelevators.MovingElevatorsClient;
import net.minecraft.client.renderer.BufferBuilder;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.opengl.GL11;

/**
 * Created 5/5/2020 by SuperMartijn642
 * <p>
 * Mica: the three buttons go into Forge's shared batch, as the doors do (see
 * {@link ElevatorDoorBlockEntityRenderer}). Each controller and remote panel used to be a draw call of
 * its own, with item lighting, a matrix and the block atlas set up around it, which made a button face
 * cost about three times a door block. The face was lit from straight above, which comes to full
 * brightness, so drawing it unlit in the batch looks the same.
 */
public class ElevatorInputBlockEntityRenderer<T extends ElevatorInputBlockEntity> extends TileEntitySpecialRenderer<T> {

    /** How far the face stands proud of the block, from the block's centre. */
    private static final double FACE = 0.51;

    @Override
    public void renderTileEntityFast(T entity, double x, double y, double z, float partialTicks, int destroyStage, float partial, BufferBuilder buffer){
        this.emit(entity, buffer, x, y, z);
    }

    /** The unbatched path, inside a moving cabin. */
    @Override
    public void render(T entity, double x, double y, double z, float partialTicks, int destroyStage, float alpha){
        ScreenUtils.bindTexture(TextureAtlases.getBlocks());
        GlStateManager.disableLighting();
        BufferBuilder buffer = Tessellator.getInstance().getBuffer();
        buffer.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
        this.emit(entity, buffer, x, y, z);
        Tessellator.getInstance().draw();
        GlStateManager.enableLighting();
    }

    private void emit(T entity, BufferBuilder buffer, double x, double y, double z){
        EnumFacing facing = entity.getFacing();
        if(facing == null || (entity instanceof ControllerBlockEntity && !((ControllerBlockEntity)entity).shouldShowButtons()))
            return;

        // Mica: the block in front worked out once rather than three times a frame.
        BlockPos front = entity.getPos().offset(facing);
        int combinedLight = entity.getWorld().getCombinedLight(front, entity.getWorld().getBlockState(front).getLightValue(entity.getWorld(), front));

        // The face's corners: the middle of the face, half a block either way along its width.
        EnumFacing side = facing.rotateY();
        double middleX = x + 0.5 + facing.getFrontOffsetX() * FACE, middleZ = z + 0.5 + facing.getFrontOffsetZ() * FACE;
        double x0 = middleX - side.getFrontOffsetX() * 0.5, z0 = middleZ - side.getFrontOffsetZ() * 0.5;
        double x1 = middleX + side.getFrontOffsetX() * 0.5, z1 = middleZ + side.getFrontOffsetZ() * 0.5;

        // Mica: one elevator lookup for all three buttons; see buttonStates().
        int buttons = entity.buttonStates();
        this.emitButton(buffer, combinedLight, x0, z0, x1, z1, y, 0, (buttons & ElevatorInputBlockEntity.BUTTON_UP) != 0);
        this.emitButton(buffer, combinedLight, x0, z0, x1, z1, y, 23, (buttons & ElevatorInputBlockEntity.BUTTON_INPUT) != 0);
        this.emitButton(buffer, combinedLight, x0, z0, x1, z1, y, 46, (buttons & ElevatorInputBlockEntity.BUTTON_DOWN) != 0);
    }

    /** Each button's sprite covers the whole face, and is transparent where the other two go. */
    private void emitButton(BufferBuilder buffer, int combinedLight, double x0, double z0, double x1, double z1, double y, int tX, boolean lit){
        int tY = lit ? 64 : 87, size = 23;
        float minU = MovingElevatorsClient.OVERLAY_SPRITE.getInterpolatedU(tX / 8f), maxU = MovingElevatorsClient.OVERLAY_SPRITE.getInterpolatedU((tX + size) / 8f);
        float minV = MovingElevatorsClient.OVERLAY_SPRITE.getInterpolatedV(tY / 8f), maxV = MovingElevatorsClient.OVERLAY_SPRITE.getInterpolatedV((tY + size) / 8f);
        int sky = combinedLight >> 16 & 0xFFFF, block = combinedLight & 0xFFFF;

        buffer.pos(x0, y + 1, z0).color(255, 255, 255, 255).tex(maxU, minV).lightmap(sky, block).endVertex();
        buffer.pos(x1, y + 1, z1).color(255, 255, 255, 255).tex(minU, minV).lightmap(sky, block).endVertex();
        buffer.pos(x1, y, z1).color(255, 255, 255, 255).tex(minU, maxV).lightmap(sky, block).endVertex();
        buffer.pos(x0, y, z0).color(255, 255, 255, 255).tex(maxU, maxV).lightmap(sky, block).endVertex();
    }
}

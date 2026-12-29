package dev.tggamesyt.xaeroseedmap.map;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.structure.FoundStructure;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import dev.tggamesyt.xaeroseedmap.structure.VisibleStructures;
import xaero.common.HudMod;
import xaero.common.graphics.CustomRenderTypes;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.hud.minimap.element.render.MinimapElementReader;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;
import xaero.hud.minimap.element.render.MinimapElementRenderProvider;
import xaero.hud.minimap.element.render.MinimapElementRenderer;

import java.util.Collections;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;

/** Structures on the minimap, as minimap elements like waypoints and tracked players. Must only be used if Xaero's Minimap is there. */
public final class MinimapStructureElements extends MinimapElementRenderer<FoundStructure, MinimapStructureElements.Context> {
    /** Blocks around the player. The minimap can't show more. */
    private static final int RANGE = 1024;
    private static final int ICON_SIZE = 10;

    static final class Context {
        Iterator<FoundStructure> structures = Collections.emptyIterator();
        MultiTextureRenderTypeRenderer icons;
        int texture;
    }

    private MinimapStructureElements() {
        super(new Reader(), new Provider(), new Context());
    }

    /** @return false if the minimap isn't ready yet */
    public static boolean register() {
        if (HudMod.INSTANCE == null || HudMod.INSTANCE.getMinimap() == null || HudMod.INSTANCE.getMinimap().getOverMapRendererHandler() == null) return false;
        HudMod.INSTANCE.getMinimap().getOverMapRendererHandler().add(new MinimapStructureElements());
        return true;
    }

    @Override
    public void preRender(MinimapElementRenderInfo info, MultiBufferSource.BufferSource vanilla, MultiTextureRenderTypeRendererProvider renderers) {
        vanilla.endBatch();
        context.structures = VisibleStructures.get(info.mapDimension, info.renderPos.x, info.renderPos.z, RANGE, RANGE, 1, ICON_SIZE).iterator();
        context.icons = renderers.getRenderer(id -> RenderSystem.setShaderTexture(0, id), MultiTextureRenderTypeRendererProvider::defaultTextureBind, CustomRenderTypes.GUI_NEAREST);
        context.texture = Minecraft.getInstance().getTextureManager().getTexture(StructureType.ICONS).getId();
    }

    @Override
    public void postRender(MinimapElementRenderInfo info, MultiBufferSource.BufferSource vanilla, MultiTextureRenderTypeRendererProvider renderers) {
        renderers.draw(context.icons);
    }

    @Override
    public boolean renderElement(FoundStructure structure, boolean highlighted, boolean outOfBounds, double depth, float scale, double partialX,
                                 double partialY, MinimapElementRenderInfo info, GuiGraphics graphics, MultiBufferSource.BufferSource vanilla) {
        if (outOfBounds) return false;
        PoseStack matrices = graphics.pose();
        matrices.pushPose();
        // without the fractions of pixels, as they would blur the icon
        float half = StructureType.sharpSize(ICON_SIZE * scale) / 2F, rows = StructureType.ICON_COUNT, top = StructureType.icon(structure.id()) / rows, bottom = top + 1 / rows;
        var matrix = matrices.last().pose();
        var buffer = context.icons.begin(context.texture);
        buffer.vertex(matrix, -half, half, 0).color(1F, 1F, 1F, 1F).uv(0, bottom).endVertex();
        buffer.vertex(matrix, half, half, 0).color(1F, 1F, 1F, 1F).uv(1, bottom).endVertex();
        buffer.vertex(matrix, half, -half, 0).color(1F, 1F, 1F, 1F).uv(1, top).endVertex();
        buffer.vertex(matrix, -half, -half, 0).color(1F, 1F, 1F, 1F).uv(0, top).endVertex();
        matrices.popPose();
        // not counted, or hundreds of them would end up above the player's arrow
        return false;
    }

    @Override
    public boolean shouldRender(MinimapElementRenderLocation location) {
        return location == MinimapElementRenderLocation.OVER_MINIMAP && SeedConfig.get().minimapStructures;
    }

    /** Below waypoints and players. */
    @Override
    public int getOrder() {
        return -100;
    }

    private static final class Provider extends MinimapElementRenderProvider<FoundStructure, Context> {
        @Override public void begin(MinimapElementRenderLocation location, Context context) {}
        @Override public boolean hasNext(MinimapElementRenderLocation location, Context context) { return context.structures.hasNext(); }
        @Override public FoundStructure getNext(MinimapElementRenderLocation location, Context context) { return context.structures.next(); }
        @Override public void end(MinimapElementRenderLocation location, Context context) {}
    }

    private static final class Reader extends MinimapElementReader<FoundStructure, Context> {
        @Override public boolean isHidden(FoundStructure structure, Context context) { return false; }
        @Override public double getRenderX(FoundStructure structure, Context context, float ticks) { return structure.x() + 0.5; }
        @Override public double getRenderY(FoundStructure structure, Context context, float ticks) { return structure.y(); }
        @Override public double getRenderZ(FoundStructure structure, Context context, float ticks) { return structure.z() + 0.5; }
        @Override public double getCoordinateScale(FoundStructure structure, Context context, MinimapElementRenderInfo info) { return info.backgroundCoordinateScale; }
        @Override public int getInteractionBoxLeft(FoundStructure structure, Context context, float ticks) { return -5; }
        @Override public int getInteractionBoxRight(FoundStructure structure, Context context, float ticks) { return 5; }
        @Override public int getInteractionBoxTop(FoundStructure structure, Context context, float ticks) { return -5; }
        @Override public int getInteractionBoxBottom(FoundStructure structure, Context context, float ticks) { return 5; }
        @Override public int getRenderBoxLeft(FoundStructure structure, Context context, float ticks) { return -5; }
        @Override public int getRenderBoxRight(FoundStructure structure, Context context, float ticks) { return 5; }
        @Override public int getRenderBoxTop(FoundStructure structure, Context context, float ticks) { return -5; }
        @Override public int getRenderBoxBottom(FoundStructure structure, Context context, float ticks) { return 5; }
        @Override public int getLeftSideLength(FoundStructure structure, Minecraft client) { return 9 + client.font.width(getMenuName(structure)); }
        @Override public String getMenuName(FoundStructure structure) { return structure.title().getString(); }
        @Override public String getFilterName(FoundStructure structure) { return getMenuName(structure); }
        @Override public int getMenuTextFillLeftPadding(FoundStructure structure) { return 0; }
        @Override public int getRightClickTitleBackgroundColor(FoundStructure structure) { return 0xFF5555AA; }
        @Override public boolean shouldScaleBoxWithOptionalScale() { return true; }
    }
}

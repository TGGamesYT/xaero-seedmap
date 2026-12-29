package dev.tggamesyt.xaeroseedmap.map;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.tggamesyt.xaeroseedmap.SeedConfig;
import dev.tggamesyt.xaeroseedmap.structure.FoundStructure;
import dev.tggamesyt.xaeroseedmap.structure.StructureType;
import dev.tggamesyt.xaeroseedmap.structure.VisibleStructures;
import xaero.map.MapProcessor;
import xaero.map.WorldMap;
import xaero.map.WorldMapSession;
import xaero.map.element.render.ElementReader;
import xaero.map.element.render.ElementRenderInfo;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderProvider;
import xaero.map.element.render.ElementRenderer;
import xaero.map.graphics.CustomRenderTypes;
import xaero.map.graphics.MapRenderHelper;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.map.gui.GuiMap;
import xaero.map.gui.IRightClickableElement;
import xaero.map.gui.dropdown.rightclick.RightClickOption;
import xaero.map.mods.SupportMods;
import xaero.map.teleport.MapTeleporter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

/** Structures on the world map, as map elements like waypoints and tracked players. */
public final class StructureElements extends ElementRenderer<FoundStructure, StructureElements.Context, StructureElements> {
    /** In pixels, if the map isn't scaled for large screens */
    private static final int ICON_SIZE = 22;
    private static final int UNKNOWN_Y = 32767;

    static final class Context {
        Iterator<FoundStructure> structures = Collections.emptyIterator();
        MultiTextureRenderTypeRenderer icons;
        VertexConsumer background;
        int texture;
    }

    public StructureElements() {
        super(new Context(), new Provider(), new Reader());
    }

    @Override
    public void preRender(ElementRenderInfo info, MultiBufferSource.BufferSource vanilla, MultiTextureRenderTypeRendererProvider renderers, boolean shadow) {
        if (shadow) {
            context.structures = Collections.emptyIterator();
            return;
        }
        Window window = Minecraft.getInstance().getWindow();
        context.structures = VisibleStructures.get(info.mapDimension, info.renderPos.x, info.renderPos.z, window.getWidth(),
                window.getHeight(), info.scale, 20 * info.screenSizeBasedScale).iterator();
        context.background = WorldMap.worldMapClientOnly.customVertexConsumers.getRenderTypeBuffers().getBuffer(CustomRenderTypes.MAP_ELEMENT_TEXT_BG);
        context.icons = renderers.getRenderer(id -> RenderSystem.setShaderTexture(0, id), MultiTextureRenderTypeRendererProvider::defaultTextureBind, CustomRenderTypes.GUI_NEAREST);
        context.texture = Minecraft.getInstance().getTextureManager().getTexture(StructureType.ICONS).getId();
    }

    @Override
    public void postRender(ElementRenderInfo info, MultiBufferSource.BufferSource vanilla, MultiTextureRenderTypeRendererProvider renderers, boolean shadow) {
        if (shadow) return;
        renderers.draw(context.icons);
        WorldMap.worldMapClientOnly.customVertexConsumers.getRenderTypeBuffers().endBatch();
    }

    @Override
    public void renderElementShadow(FoundStructure structure, boolean hovered, float scale, double partialX, double partialY, ElementRenderInfo info,
                                    GuiGraphics graphics, MultiBufferSource.BufferSource vanilla, MultiTextureRenderTypeRendererProvider renderers) {}

    @Override
    public boolean renderElement(FoundStructure structure, boolean hovered, double depth, float scale, double partialX, double partialY,
                                 ElementRenderInfo info, GuiGraphics graphics, MultiBufferSource.BufferSource vanilla,
                                 MultiTextureRenderTypeRendererProvider renderers) {
        PoseStack matrices = graphics.pose();
        int size = StructureType.sharpSize(ICON_SIZE * scale);
        matrices.pushPose();
        // without the fractions of pixels, as they would blur the icon
        if (hovered) {
            matrices.translate(0, 0, depth);
            Font font = Minecraft.getInstance().font;
            Component name = structure.title();
            int width = font.width(name);
            matrices.pushPose();
            matrices.translate(-size / 2F, 0, 0);
            matrices.scale(2 * scale, 2 * scale, 1);
            MapRenderHelper.fillIntoExistingBuffer(matrices.last().pose(), context.background, -4 - width, -6, -1, 6, 0, 0, 0, 0.47F);
            graphics.drawString(font, name, -2 - width, -4, 0xFFFFFFFF);
            matrices.popPose();
        }
        int texture = StructureType.ICON_SIZE;
        MapRenderHelper.blitIntoMultiTextureRenderer(matrices.last().pose(), context.icons, -size / 2F, -size / 2F,
                0, StructureType.icon(structure.id()) * texture, size, size, texture, texture, 1, 1, 1, 1, texture, texture * StructureType.ICON_COUNT, context.texture);
        matrices.popPose();
        // Xaero draws each further element a bit higher, and hundreds of structures would end up above the player's arrow
        return false;
    }

    @Override
    public boolean shouldRender(ElementRenderLocation location, boolean shadow) {
        return !shadow && SeedConfig.get().structures;
    }

    @Override
    public boolean shouldRenderHovered(boolean shadow) {
        return !shadow;
    }

    /** Below waypoints and players. */
    @Override
    public int getOrder() {
        return -100;
    }

    /** The positions are those in the dimension of the map already. */
    @Override
    public boolean shouldBeDimScaled() {
        return false;
    }

    private static final class Provider extends ElementRenderProvider<FoundStructure, Context> {
        @Override public void begin(ElementRenderLocation location, Context context) {}
        @Override public boolean hasNext(ElementRenderLocation location, Context context) { return context.structures.hasNext(); }
        @Override public FoundStructure getNext(ElementRenderLocation location, Context context) { return context.structures.next(); }
        @Override public void end(ElementRenderLocation location, Context context) {}
    }

    private static final class Reader extends ElementReader<FoundStructure, Context, StructureElements> {
        @Override public boolean isHidden(FoundStructure structure, Context context) { return !SeedConfig.get().isShown(structure.type().name()); }
        @Override public double getRenderX(FoundStructure structure, Context context, float ticks) { return structure.x() + 0.5; }
        @Override public double getRenderZ(FoundStructure structure, Context context, float ticks) { return structure.z() + 0.5; }
        @Override public int getInteractionBoxLeft(FoundStructure structure, Context context, float ticks) { return -11; }
        @Override public int getInteractionBoxRight(FoundStructure structure, Context context, float ticks) { return 11; }
        @Override public int getInteractionBoxTop(FoundStructure structure, Context context, float ticks) { return -11; }
        @Override public int getInteractionBoxBottom(FoundStructure structure, Context context, float ticks) { return 11; }
        @Override public int getRenderBoxLeft(FoundStructure structure, Context context, float ticks) { return -16; }
        @Override public int getRenderBoxRight(FoundStructure structure, Context context, float ticks) { return 16; }
        @Override public int getRenderBoxTop(FoundStructure structure, Context context, float ticks) { return -16; }
        @Override public int getRenderBoxBottom(FoundStructure structure, Context context, float ticks) { return 16; }
        @Override public int getLeftSideLength(FoundStructure structure, Minecraft client) { return 9 + client.font.width(getMenuName(structure)); }
        @Override public String getMenuName(FoundStructure structure) { return structure.title().getString(); }
        @Override public String getFilterName(FoundStructure structure) { return getMenuName(structure); }
        @Override public int getMenuTextFillLeftPadding(FoundStructure structure) { return 0; }
        @Override public int getRightClickTitleBackgroundColor(FoundStructure structure) { return 0xFF5555AA; }
        @Override public boolean shouldScaleBoxWithOptionalScale() { return true; }
        @Override public boolean isInteractable(ElementRenderLocation location, FoundStructure structure) { return true; }
        @Override public boolean isRightClickValid(FoundStructure structure) { return true; }

        @Override
        public ArrayList<RightClickOption> getRightClickOptions(FoundStructure structure, IRightClickableElement target) {
            ArrayList<RightClickOption> options = new ArrayList<>();
            options.add(option(getMenuName(structure), "", options.size(), target, screen -> {}));
            String gray = ChatFormatting.GRAY.toString();
            options.add(option(structure.id().toString(), gray, options.size(), target, screen -> {}));
            options.add(option(String.format("X: %d, Z: %d", structure.x(), structure.z()), gray, options.size(), target, screen -> {}));
            if (SupportMods.minimap()) {
                options.add(option("gui.xaeroseedmap.create_waypoint", "", options.size(), target, screen -> {
                    if (!(screen instanceof GuiMap map)) return;
                    MapProcessor processor = processor();
                    double scale = processor.getMapWorld().getCurrentDimension().calculateDimScale(processor.getWorldDimensionTypeRegistry());
                    SupportMods.xaeroMinimap.createWaypoint(map, structure.x(), UNKNOWN_Y, structure.z(), scale, false);
                }));
            }
            options.add(option("gui.xaeroseedmap.teleport", "", options.size(), target, screen -> {
                ResourceKey<Level> dimension = processor().getMapWorld().getCurrentDimensionId();
                boolean here = dimension == Minecraft.getInstance().level.dimension();
                new MapTeleporter().teleport(screen, processor().getMapWorld(), structure.x(), structure.y(), structure.z(), here ? null : dimension);
            }));
            options.add(option("gui.xaeroseedmap.hide", "", options.size(), target,
                    screen -> SeedConfig.get().setShown(structure.type().name(), false)));
            return options;
        }

        private static MapProcessor processor() {
            return WorldMapSession.getCurrentSession().getMapProcessor();
        }

        private interface Action {
            void run(Screen screen);
        }

        private static RightClickOption option(String name, String colour, int index, IRightClickableElement target, Action action) {
            return new RightClickOption(name, index, target) {
                @Override
                public String getDisplayName() {
                    return colour + super.getDisplayName();
                }

                @Override
                public void onAction(Screen screen) {
                    action.run(screen);
                }
            };
        }
    }
}

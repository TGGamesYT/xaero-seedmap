package dev.tggamesyt.xaeroseedmap;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.spongepowered.asm.service.MixinService;

/** Picks the copy of the mod that fits the running Minecraft version and the names the mod loader uses for its code. */
public class MixinSelector implements IMixinConfigPlugin {
    /** Every version of Minecraft that has its own copy, newest first. */
    private static final String[][] VERSIONS = {
            // name, a class that was new in it, the same in the names that Fabric uses before 26.1 (intermediary)
            {"v26_4", "gui.GuiPipeline"},
            {"v26_3", "player.ItemActivation"},
            {"v26_2", "gui.Hud"},
            {"v26_1", "gui.GuiGraphicsExtractor"},
            {"v1_21_11", "model.effects.SpearAnimations", "class_12152"},
            {"v1_21_10", "renderer.SubmitNodeCollector", "class_11659"},
            {"v1_21_8", "color.ColorLerper", "class_11462"},
            {"v1_21_5", "particle.FireflyParticle", "class_10748"},
            {"v1_21_4", "ClientBootstrap", "class_10395"},
            {"v1_21_3", "ScrollWheelHandler", "class_9928"},
            {"v1_21_1", "DeltaTracker", "class_9779"},
            {"v1_20_4", "model.BreezeModel", "class_8973"},
            {"v1_20_1", "Minecraft", "class_310"},
    };
    /** The package with that copy, null on a dedicated server. */
    static final String VERSION = version();

    private static String version() {
        boolean intermediary = find("net.minecraft.class_310") != null;
        for (String[] version : VERSIONS) {
            if (intermediary ? version.length > 2 && find("net.minecraft." + version[2]) != null : find("net.minecraft.client." + version[1]) != null) {
                return version[0] + (intermediary ? ".fabric" : isSrg() ? ".srg" : "");
            }
        }
        return null;
    }

    /** Whether methods and fields have the names of Forge before 1.20.6 (SRG). */
    private static boolean isSrg() {
        ClassNode poseStack = find("com.mojang.blaze3d.vertex.PoseStack");
        return poseStack != null && poseStack.methods.stream().noneMatch(method -> method.name.equals("popPose"));
    }

    @Override
    public List<String> getMixins() {
        if (VERSION == null) {
            return List.of();
        }
        List<String> mixins = new ArrayList<>(List.of("BranchTextureRendererMixin", "ClientPacketListenerMixin",
                "GuiWorldMapSettingsMixin", "HolderMixin", "MapPixelAccessor", "MinecraftMixin", "NoiseGeneratorAccessor",
                "PalettedBlockInfoListMixin", "RegionTextureMixin", "ShaderMixin", "TagMixin"));
        switch (VERSION) {
            case "v26_4" -> mixins.addAll(List.of("ClientCommonPacketListenerMixin", "CommandBoxAccessor", "MapRenderHelperMixin", "RendererProviderMixin", "ScreenBaseMixin"));
            case "v26_3" -> mixins.addAll(List.of("BlenderInvoker", "MapRenderHelperMixin", "RendererProviderMixin", "ScreenBaseMixin"));
            default -> mixins.addAll(List.of("ChunkAccessAccessor", "ClimateSamplerAccessor", "GuiMapMixin", "NoiseChunkInvoker"));
        }
        if (find("xaero.common.mods.SupportXaeroWorldmap") != null) {
            mixins.add("SupportXaeroWorldmapMixin");
        }
        return mixins.stream().map(mixin -> VERSION + "." + mixin).toList();
    }

    private static ClassNode find(String name) {
        try {
            // Doesn't load the class, which would be too early for mixins
            return MixinService.getService().getBytecodeProvider().getClassNode(name);
        } catch (ClassNotFoundException | IOException e) {
            return null;
        }
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}

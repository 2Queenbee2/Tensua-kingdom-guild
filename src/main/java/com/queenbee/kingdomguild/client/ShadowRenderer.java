package com.queenbee.kingdomguild.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.queenbee.kingdomguild.KingdomGuild;
import com.queenbee.kingdomguild.trial.ShadowEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidArmorModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.resources.ResourceLocation;

import java.util.UUID;

/** Draws the Shadow as a dark silhouette of the challenger (their skin and gear, unlit), with glowing eyes. */
public class ShadowRenderer extends HumanoidMobRenderer<ShadowEntity, PlayerModel<ShadowEntity>> {
    private static final RenderType EYES = RenderType.eyes(ResourceLocation.fromNamespaceAndPath(KingdomGuild.MODID, "textures/entity/shadow_eyes.png"));

    public ShadowRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new PlayerModel<>(ctx.bakeLayer(ModelLayers.PLAYER), false), 0.5f);
        addLayer(new HumanoidArmorLayer<>(this, new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidArmorModel<>(ctx.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)), ctx.getModelManager()));
        addLayer(new EyesLayer<>(this) {
            @Override public RenderType renderType() { return EYES; }
        });
    }

    @Override
    public void render(ShadowEntity e, float yaw, float partialTick, PoseStack pose, MultiBufferSource buffers, int packedLight) {
        // no light at all: the skin and armour read as a black shadow of the player
        super.render(e, yaw, partialTick, pose, buffers, net.minecraft.client.renderer.LightTexture.pack(0, 0));
    }

    @Override
    protected void renderNameTag(ShadowEntity e, net.minecraft.network.chat.Component name, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        super.renderNameTag(e, name, pose, buffers, net.minecraft.client.renderer.LightTexture.FULL_BRIGHT, partialTick);
    }

    @Override
    public ResourceLocation getTextureLocation(ShadowEntity e) {
        UUID id = e.copyOf().orElse(e.getUUID());
        var conn = Minecraft.getInstance().getConnection();
        PlayerInfo info = conn == null ? null : conn.getPlayerInfo(id);
        return info != null ? info.getSkin().texture() : DefaultPlayerSkin.get(id).texture();
    }
}

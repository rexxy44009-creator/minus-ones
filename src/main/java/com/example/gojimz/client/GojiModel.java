package com.example.gojimz.client;

import com.example.gojimz.GojiMZMod;
import com.example.gojimz.entity.GojiEntity;
import net.minecraft.resources.ResourceLocation;
import software.bernie.geckolib.model.GeoModel;

public class GojiModel extends GeoModel<GojiEntity> {
    private static final ResourceLocation MODEL =
            new ResourceLocation(GojiMZMod.MODID, "geo/gojidraw_g_minus_zero.geo.json");
    private static final ResourceLocation TEXTURE =
            new ResourceLocation(GojiMZMod.MODID, "textures/entity/gojidraw_g_minus_zero.png");
    private static final ResourceLocation TEXTURE_BRUN =
            new ResourceLocation(GojiMZMod.MODID, "textures/entity/gojidraw_g_minus_zero_brun.png");
    private static final ResourceLocation ANIMATION =
            new ResourceLocation(GojiMZMod.MODID, "animations/gojidraw_g_minus_zero.animation.json");

    @Override
    public ResourceLocation getModelResource(GojiEntity animatable) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(GojiEntity animatable) {
        return animatable.isBrun() ? TEXTURE_BRUN : TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(GojiEntity animatable) {
        return ANIMATION;
    }
}

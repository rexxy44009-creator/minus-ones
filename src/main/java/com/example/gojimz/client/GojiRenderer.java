package com.example.gojimz.client;

import com.example.gojimz.entity.GojiEntity;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

public class GojiRenderer extends GeoEntityRenderer<GojiEntity> {
    public GojiRenderer(EntityRendererProvider.Context context) {
        super(context, new GojiModel());
        this.shadowRadius = 6.0F;
        this.addRenderLayer(new GojiGlowLayer(this));
    }
}

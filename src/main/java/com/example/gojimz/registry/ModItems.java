package com.example.gojimz.registry;

import com.example.gojimz.GojiMZMod;
import net.minecraft.world.item.Item;
import net.minecraftforge.common.ForgeSpawnEggItem;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public class ModItems {
    public static final DeferredRegister<Item> ITEMS =
            DeferredRegister.create(ForgeRegistries.ITEMS, GojiMZMod.MODID);

    public static final RegistryObject<Item> GOJI_SPAWN_EGG = ITEMS.register("g_minus_zero_spawn_egg",
            () -> new ForgeSpawnEggItem(ModEntities.GOJI, 0x1E2226, 0x3AA0FF, new Item.Properties()));
}

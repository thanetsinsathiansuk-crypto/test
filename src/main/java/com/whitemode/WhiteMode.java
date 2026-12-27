package com.whitemode;

import com.whitemode.server.ServerEvents;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

@Mod(WhiteMode.ID)
public class WhiteMode {
    public static final String ID = "whitemode";
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    public static final DeferredItem<Item> SWORD = ITEMS.register("glass_sword",
            () -> new Item(new Item.Properties().stacksTo(1).fireResistant().rarity(Rarity.EPIC)));

    public WhiteMode(IEventBus modBus, ModContainer container) {
        ITEMS.register(modBus);
        modBus.addListener(Net::register);
        // vanilla caps max health at 1024; raise the cap (needs the access transformer)
        modBus.addListener((FMLCommonSetupEvent e) -> e.enqueueWork(() ->
                ((RangedAttribute) Attributes.MAX_HEALTH.value()).maxValue = 1_000_000.0));
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        ServerEvents.register(NeoForge.EVENT_BUS);
    }
}

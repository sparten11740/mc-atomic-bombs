package dev.atomicbombs.registry;

import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;

/** Items that are not a block's; the bombs' own items are registered with their blocks in ModBlocks. */
public final class ModItems {
    /**
     * The part both survival bombs, the Fat Man and its seeker, are crafted round (see the recipes in src/data-*). Its
     * own recipe takes blaze powder, so a bomb in survival costs a trip to a Nether fortress first.
     */
    public static final Registered<Item, Item> PLUTONIUM_CORE = item("plutonium_core");

    private ModItems() {
    }

    /** Since 1.21.2 an item's properties carry its registry key. */
    private static Registered<Item, Item> item(String name) {
        return Platform.registerKeyed(Registries.ITEM, name, key -> {
            Item.Properties properties = new Item.Properties();
            //? if >=1.21.2
            /*properties.setId(key);*/
            return new Item(properties);
        });
    }

    /** Lists the items in the creative tab; loading the class for it registers everything above. */
    public static void register() {
        Platform.addToCreativeTab(CreativeModeTabs.INGREDIENTS, PLUTONIUM_CORE);
    }
}

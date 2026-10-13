package dev.ultrasplosive.registry;

import dev.ultrasplosive.Ultrasplosive;
import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.NukeBlock;
import dev.ultrasplosive.block.SeekerBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Ultrasplosive.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Ultrasplosive.MOD_ID);

    public static final DeferredBlock<NukeBlock> NUKE = BLOCKS.registerBlock(
        "nuke",
        NukeBlock::new,
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_YELLOW)
            .strength(4.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
            // A piston moving one part would tear the 16-block assembly apart.
            .pushReaction(PushReaction.BLOCK)
    );
    public static final DeferredItem<BlockItem> NUKE_ITEM = ITEMS.registerSimpleBlockItem(
        "nuke",
        NUKE,
        new Item.Properties()
    );

    /** Pink-and-black creative variant with a control panel for yield, fuse and the rest. */
    public static final DeferredBlock<CreativeNukeBlock> CREATIVE_NUKE = BLOCKS.registerBlock(
        "creative_nuke",
        CreativeNukeBlock::new,
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_MAGENTA)
            .strength(4.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
            .pushReaction(PushReaction.BLOCK)
    );
    public static final DeferredItem<BlockItem> CREATIVE_NUKE_ITEM = ITEMS.registerSimpleBlockItem(
        "creative_nuke",
        CREATIVE_NUKE,
        new Item.Properties()
    );

    /** The quarter-size bomb that, once armed, hops or burrows after players or mobs; see SeekerBlock. */
    public static final DeferredBlock<SeekerBlock> NUKE_SEEKER = BLOCKS.registerBlock(
        "nuke_seeker",
        SeekerBlock::new,
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_YELLOW)
            .strength(2.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
    );
    public static final DeferredItem<BlockItem> NUKE_SEEKER_ITEM = ITEMS.registerSimpleBlockItem(
        "nuke_seeker",
        NUKE_SEEKER,
        new Item.Properties()
    );

    private ModBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        modEventBus.addListener(ModBlocks::addToCreativeTab);
    }

    private static void addToCreativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.REDSTONE_BLOCKS) {
            event.accept(NUKE_ITEM);
            event.accept(CREATIVE_NUKE_ITEM);
            event.accept(NUKE_SEEKER_ITEM);
        }
    }
}

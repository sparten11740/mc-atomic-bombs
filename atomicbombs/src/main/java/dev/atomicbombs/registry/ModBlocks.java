package dev.atomicbombs.registry;

import dev.atomicbombs.block.CreativeNukeBlock;
import dev.atomicbombs.block.NukeBlock;
import dev.atomicbombs.block.SeekerBlock;
import dev.atomicbombs.block.SundialBlock;
import dev.atomicbombs.platform.Platform;
import dev.atomicbombs.platform.Registered;
import java.util.function.Function;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** The mod's bombs as blocks, each with its item, listed in the Redstone Blocks creative tab. */
public final class ModBlocks {
    /** The Fat Man, the survival bomb. */
    public static final Registered<Block, NukeBlock> NUKE = block("nuke", NukeBlock::new, BlockBehaviour.Properties.of()
        .mapColor(MapColor.COLOR_YELLOW)
        .strength(4.0F, 1200.0F)
        .sound(SoundType.METAL)
        .noOcclusion()
        // A piston moving one part would tear the 16-block assembly apart.
        .pushReaction(PushReaction.BLOCK));
    /** The Fat Man's item. */
    public static final Registered<Item, BlockItem> NUKE_ITEM = blockItem("nuke", NUKE);

    /** Pink-and-black creative variant with a control panel for yield, fuse and the rest. */
    public static final Registered<Block, CreativeNukeBlock> CREATIVE_NUKE = block("creative_nuke", CreativeNukeBlock::new,
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_MAGENTA)
            .strength(4.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
            .pushReaction(PushReaction.BLOCK));
    /** The creative Fat Man's item. */
    public static final Registered<Item, BlockItem> CREATIVE_NUKE_ITEM = blockItem("creative_nuke", CREATIVE_NUKE);

    /** The small torpedo that, once armed, hops or burrows after players or mobs; see SeekerBlock. */
    public static final Registered<Block, SeekerBlock> NUKE_SEEKER = block("nuke_seeker", SeekerBlock::new,
        BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_GRAY)
            .strength(2.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion());
    /** The seeker's item, which a defused seeker also hands back. */
    public static final Registered<Item, BlockItem> NUKE_SEEKER_ITEM = blockItem("nuke_seeker", NUKE_SEEKER);

    /**
     * Sundial: the ten-gigaton bomb that ends the world. Creative only, and too tough to break or blow apart in
     * survival; nothing pushes it.
     */
    public static final Registered<Block, SundialBlock> SUNDIAL = block("sundial", SundialBlock::new, BlockBehaviour.Properties.of()
        .mapColor(MapColor.COLOR_BLACK)
        .strength(-1.0F, 3600000.0F)
        .sound(SoundType.NETHERITE_BLOCK)
        .noOcclusion()
        .pushReaction(PushReaction.BLOCK));
    /** Sundial's item. */
    public static final Registered<Item, BlockItem> SUNDIAL_ITEM = blockItem("sundial", SUNDIAL);

    private ModBlocks() {
    }

    /** Since 1.21.2 a block's properties carry its registry key. */
    private static <B extends Block> Registered<Block, B> block(
        String name, Function<BlockBehaviour.Properties, B> factory, BlockBehaviour.Properties properties
    ) {
        return Platform.registerKeyed(Registries.BLOCK, name, key -> {
            //? if >=1.21.2
            /*properties.setId(key);*/
            return factory.apply(properties);
        });
    }

    /** Since 1.21.2 an item's properties carry its registry key, and a block item takes its name from the block. */
    private static Registered<Item, BlockItem> blockItem(String name, Registered<Block, ? extends Block> block) {
        return Platform.registerKeyed(Registries.ITEM, name, key -> {
            Item.Properties properties = new Item.Properties();
            //? if >=1.21.2
            /*properties.setId(key).useBlockDescriptionPrefix();*/
            return new BlockItem(block.get(), properties);
        });
    }

    /** Lists the bombs in the creative tab; loading the class for it registers everything above. */
    public static void register() {
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, NUKE_ITEM);
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, CREATIVE_NUKE_ITEM);
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, NUKE_SEEKER_ITEM);
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, SUNDIAL_ITEM);
    }
}

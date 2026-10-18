package dev.ultrasplosive.registry;

import dev.ultrasplosive.block.CreativeNukeBlock;
import dev.ultrasplosive.block.NukeBlock;
import dev.ultrasplosive.block.SeekerBlock;
import dev.ultrasplosive.platform.Platform;
import dev.ultrasplosive.platform.Registered;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

public final class ModBlocks {
    public static final Registered<Block, NukeBlock> NUKE = Platform.register(
        Registries.BLOCK,
        "nuke",
        () -> new NukeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_YELLOW)
            .strength(4.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
            // A piston moving one part would tear the 16-block assembly apart.
            .pushReaction(PushReaction.BLOCK))
    );
    public static final Registered<Item, BlockItem> NUKE_ITEM = blockItem("nuke", NUKE);

    /** Pink-and-black creative variant with a control panel for yield, fuse and the rest. */
    public static final Registered<Block, CreativeNukeBlock> CREATIVE_NUKE = Platform.register(
        Registries.BLOCK,
        "creative_nuke",
        () -> new CreativeNukeBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_MAGENTA)
            .strength(4.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion()
            .pushReaction(PushReaction.BLOCK))
    );
    public static final Registered<Item, BlockItem> CREATIVE_NUKE_ITEM = blockItem("creative_nuke", CREATIVE_NUKE);

    /** The quarter-size bomb that, once armed, hops or burrows after players or mobs; see SeekerBlock. */
    public static final Registered<Block, SeekerBlock> NUKE_SEEKER = Platform.register(
        Registries.BLOCK,
        "nuke_seeker",
        () -> new SeekerBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.COLOR_YELLOW)
            .strength(2.0F, 1200.0F)
            .sound(SoundType.METAL)
            .noOcclusion())
    );
    public static final Registered<Item, BlockItem> NUKE_SEEKER_ITEM = blockItem("nuke_seeker", NUKE_SEEKER);

    private ModBlocks() {
    }

    private static Registered<Item, BlockItem> blockItem(String name, Registered<Block, ? extends Block> block) {
        return Platform.register(Registries.ITEM, name, () -> new BlockItem(block.get(), new Item.Properties()));
    }

    public static void register() {
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, NUKE_ITEM);
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, CREATIVE_NUKE_ITEM);
        Platform.addToCreativeTab(CreativeModeTabs.REDSTONE_BLOCKS, NUKE_SEEKER_ITEM);
    }
}

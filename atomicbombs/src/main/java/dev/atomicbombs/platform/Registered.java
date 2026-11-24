package dev.atomicbombs.platform;

import java.util.function.Supplier;
import net.minecraft.core.Holder;

/**
 * A registered game object: {@link #get()} for the object itself, {@link #holder()} where the game wants a
 * registry holder (sounds, mob effects). Neither is readable before registration is over.
 */
public interface Registered<R, T extends R> extends Supplier<T> {
    /** The registry holder for the object, for game methods that take one. */
    Holder<R> holder();
}

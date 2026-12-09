package fr.rx0kas.fasterrandom;

/** Implemented on {@code Xoroshiro128PlusPlus} by a mixin. */
public interface ReseedableXoroshiro {
	void fasterrandom$reseed(long seedLo, long seedHi);
}

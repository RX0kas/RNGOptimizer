package fr.rx0kas.rngoptimizer;

/** Implemented on {@code Xoroshiro128PlusPlus} by a mixin. */
public interface ReseedableXoroshiro {
	void rngoptimizer$reseed(long seedLo, long seedHi);
}

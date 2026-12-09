package fr.rx0kas.rngoptimizer;

import java.util.function.LongFunction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;

/**
 * Runs a fixed sequence of calls on a {@link RandomSource} and folds every result into one hash.
 *
 * <p>This file also compiles on its own against the unmodified Minecraft jar: running {@link #main}
 * there prints the vanilla reference hashes stored in {@code VanillaParityTest}.
 */
public final class RandomTrace {
	public static final long[] SEEDS = {
		0L, 1L, -1L, 42L, Long.MIN_VALUE, Long.MAX_VALUE, 0x5DEECE66DL, RandomSupport.SILVER_RATIO_64, 8682522807148012L
	};

	public static final String[] SOURCES = {"legacy", "xoroshiro", "xoroshiro128", "worldgen_legacy", "worldgen_xoroshiro"};

	private RandomTrace() {
	}

	public static LongFunction<RandomSource> factory(final String name) {
		return switch (name) {
			case "legacy" -> LegacyRandomSource::new;
			case "xoroshiro" -> XoroshiroRandomSource::new;
			case "xoroshiro128" -> seed -> new XoroshiroRandomSource(seed, ~seed);
			case "worldgen_legacy" -> seed -> new WorldgenRandom(new LegacyRandomSource(seed));
			case "worldgen_xoroshiro" -> seed -> new WorldgenRandom(new XoroshiroRandomSource(seed));
			default -> throw new IllegalArgumentException(name);
		};
	}

	public static long trace(final RandomSource random, final long seed) {
		long h = 0x9E3779B97F4A7C15L;
		for (int round = 0; round < 3; round++) {
			for (int i = 0; i < 64; i++) {
				h = mix(h, random.nextInt());
				h = mix(h, random.nextInt(1 + (i * 37 & 1023)));
				h = mix(h, random.nextInt(1 << (i & 30)));
				h = mix(h, random.nextLong());
				h = mix(h, random.nextBoolean() ? 1 : 0);
				h = mix(h, Float.floatToRawIntBits(random.nextFloat()));
				h = mix(h, Double.doubleToRawLongBits(random.nextDouble()));
				h = mix(h, random.nextIntBetweenInclusive(-5, 17));
			}

			// Odd number of gaussians leaves one pending, then setSeed must discard it.
			for (int i = 0; i < 7; i++) {
				h = mix(h, Double.doubleToRawLongBits(random.nextGaussian()));
			}

			random.setSeed(seed + round * 31L);
			h = mix(h, Double.doubleToRawLongBits(random.nextGaussian()));
			random.consumeCount(5);
			h = mix(h, random.nextLong());

			if (random instanceof WorldgenRandom worldgen) {
				h = mix(h, worldgen.setDecorationSeed(seed, round - 1, round * 7));
				worldgen.setFeatureSeed(seed, round, 3);
				h = mix(h, Double.doubleToRawLongBits(worldgen.nextGaussian()));
				worldgen.setLargeFeatureSeed(seed, -round, round);
				h = mix(h, worldgen.nextInt(100));
			}

			RandomSource fork = random.fork();
			h = mix(h, fork.nextLong());
			h = mix(h, Double.doubleToRawLongBits(fork.nextGaussian()));
			h = mix(h, random.forkPositional().at(round, -64 + round, 1000 * round).nextLong());
			// Arbitrary test input, NOT the mod id: the vanilla reference hashes were generated with
			// this exact string, so it must never change (it predates the rename to RNG Optimizer).
			h = mix(h, random.forkPositional().fromHashOf("fasterrandom:" + round).nextLong());
		}

		return h;
	}

	private static long mix(final long h, final long value) {
		long z = (h ^ value) * 0xBF58476D1CE4E5B9L;
		z = (z ^ z >>> 27) * 0x94D049BB133111EBL;
		return z ^ z >>> 31;
	}

	public static void main() {
		for (String source : SOURCES) {
			LongFunction<RandomSource> factory = factory(source);
			StringBuilder line = new StringBuilder("\t\tMap.entry(\"").append(source).append("\", new long[] {");
			for (int i = 0; i < SEEDS.length; i++) {
				line.append(i == 0 ? "" : ", ").append(trace(factory.apply(SEEDS[i]), SEEDS[i])).append('L');
			}
			System.out.println(line.append("}),"));
		}
	}
}

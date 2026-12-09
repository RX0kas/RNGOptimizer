package fr.rx0kas.rngoptimizer.benchmark;

import java.util.concurrent.TimeUnit;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.infra.Blackhole;

/**
 * Runs against whatever {@code net.minecraft} classes are first on the classpath: vanilla for
 * {@code benchmarkVanilla}, mixin-patched for {@code benchmarkPatched}.
 */
@State(Scope.Thread)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(TimeUnit.NANOSECONDS)
public class RandomSourceBenchmark {
	private static final long WORLD_SEED = 1234567890123L;

	private RandomSource legacy;
	private RandomSource xoroshiro;
	private WorldgenRandom worldgen;
	private long seed;
	private int chunk;

	@Setup
	public void setup() {
		this.legacy = new LegacyRandomSource(42L);
		this.xoroshiro = new XoroshiroRandomSource(42L);
		this.worldgen = new WorldgenRandom(new XoroshiroRandomSource(0L));
	}

	// --- Hot calls on an existing LegacyRandomSource (Entity.random, Level.random, ...) ---

	@Benchmark
	public int legacyNextInt() {
		return this.legacy.nextInt();
	}

	@Benchmark
	public int legacyNextIntBound() {
		return this.legacy.nextInt(100);
	}

	@Benchmark
	public double legacyNextDouble() {
		return this.legacy.nextDouble();
	}

	@Benchmark
	public double legacyNextGaussian() {
		return this.legacy.nextGaussian();
	}

	// --- Creating short-lived randoms (every Particle, Entity, sound...) ---

	@Benchmark
	public RandomSource legacyCreate() {
		return new LegacyRandomSource(this.seed++);
	}

	/** What a particle does: RandomSource.create() in its constructor, then a few floats. */
	@Benchmark
	public void particleLikeCreateAndUse(final Blackhole bh) {
		RandomSource random = RandomSource.create();
		bh.consume(random.nextFloat());
		bh.consume(random.nextFloat());
		bh.consume(random.nextFloat());
		bh.consume(random.nextInt(4));
	}

	// --- Xoroshiro ---

	/** Control: the mod does not change this path. */
	@Benchmark
	public long xoroshiroNextLong() {
		return this.xoroshiro.nextLong();
	}

	@Benchmark
	public RandomSource xoroshiroCreate() {
		return new XoroshiroRandomSource(this.seed++);
	}

	@Benchmark
	public long xoroshiroSetSeed() {
		this.xoroshiro.setSeed(this.seed++);
		return this.xoroshiro.nextLong();
	}

	/** Roughly the reseeding pattern of decorating one chunk: one decoration seed, many feature seeds. */
	@Benchmark
	public void worldgenChunkDecorationSeeding(final Blackhole bh) {
		int x = this.chunk++;
		long decorationSeed = this.worldgen.setDecorationSeed(WORLD_SEED, x, -x);
		for (int step = 0; step < 11; step++) {
			for (int index = 0; index < 8; index++) {
				this.worldgen.setFeatureSeed(decorationSeed, index, step);
				bh.consume(this.worldgen.nextInt(16));
				bh.consume(this.worldgen.nextInt(16));
				bh.consume(this.worldgen.nextFloat());
			}
		}
	}
}

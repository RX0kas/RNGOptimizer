package fr.rx0kas.fasterrandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Same output as vanilla, cheaper per call and per instance.
 *
 * <ul>
 *   <li>The 48-bit LCG state lives in a plain {@code long} instead of an {@link AtomicLong}, so
 *       {@link #next(int)} no longer does a compare-and-swap. Vanilla only used the CAS to detect
 *       (and crash on) concurrent use; this class is single-threaded by contract.</li>
 *   <li>The {@link MarsagliaPolarGaussian} helper is created on the first {@link #nextGaussian()}
 *       call instead of in the constructor, like {@code SingleThreadedRandomSource} already does.</li>
 * </ul>
 *
 * The vanilla {@code seed} and {@code gaussianSource} fields are left {@code null}.
 */
@Mixin(LegacyRandomSource.class)
public abstract class LegacyRandomSourceMixin {
	@Unique
	private long fasterrandom$seed;

	@Unique
	private @Nullable MarsagliaPolarGaussian fasterrandom$gaussian;

	@WrapOperation(
		method = "<init>",
		at = @At(value = "NEW", target = "java/util/concurrent/atomic/AtomicLong")
	)
	private @Nullable AtomicLong fasterrandom$skipAtomicSeed(final Operation<AtomicLong> original) {
		return null;
	}

	@WrapOperation(
		method = "<init>",
		at = @At(value = "NEW", target = "net/minecraft/world/level/levelgen/MarsagliaPolarGaussian")
	)
	private @Nullable MarsagliaPolarGaussian fasterrandom$skipEagerGaussian(
		final RandomSource source, final Operation<MarsagliaPolarGaussian> original
	) {
		return null;
	}

	/**
	 * @author RX0kas
	 * @reason Plain field instead of AtomicLong; lazily created gaussian helper.
	 */
	@Overwrite
	public void setSeed(final long seed) {
		this.fasterrandom$seed = (seed ^ 25214903917L) & 281474976710655L;
		if (this.fasterrandom$gaussian != null) {
			this.fasterrandom$gaussian.reset();
		}
	}

	/**
	 * @author RX0kas
	 * @reason Plain field instead of an AtomicLong compare-and-swap on every call.
	 */
	@Overwrite
	public int next(final int bits) {
		long newSeed = this.fasterrandom$seed * 25214903917L + 11L & 281474976710655L;
		this.fasterrandom$seed = newSeed;
		return (int)(newSeed >> 48 - bits);
	}

	/**
	 * @author RX0kas
	 * @reason Create the gaussian helper on first use only.
	 */
	@Overwrite
	public double nextGaussian() {
		MarsagliaPolarGaussian gaussian = this.fasterrandom$gaussian;
		if (gaussian == null) {
			gaussian = new MarsagliaPolarGaussian((RandomSource)(Object)this);
			this.fasterrandom$gaussian = gaussian;
		}

		return gaussian.nextGaussian();
	}
}

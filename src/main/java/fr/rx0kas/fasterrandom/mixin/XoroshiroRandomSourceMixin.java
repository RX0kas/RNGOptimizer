package fr.rx0kas.fasterrandom.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import fr.rx0kas.fasterrandom.ReseedableXoroshiro;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.MarsagliaPolarGaussian;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus;
import net.minecraft.world.level.levelgen.XoroshiroRandomSource;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Same output as vanilla, fewer allocations.
 *
 * <ul>
 *   <li>The {@link MarsagliaPolarGaussian} helper is created on the first {@link #nextGaussian()}
 *       call instead of in every constructor. The vanilla {@code gaussianSource} field is left
 *       {@code null}.</li>
 *   <li>{@link #setSeed(long)} reseeds the existing {@link Xoroshiro128PlusPlus} in place instead of
 *       allocating a new generator plus two {@code Seed128bit} records. This matters for
 *       {@code WorldgenRandom}, which reseeds many times per chunk.</li>
 * </ul>
 */
@Mixin(XoroshiroRandomSource.class)
public abstract class XoroshiroRandomSourceMixin {
	@Shadow
	private Xoroshiro128PlusPlus randomNumberGenerator;

	@Unique
	private @Nullable MarsagliaPolarGaussian fasterrandom$gaussian;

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
	 * @reason Reseed the generator in place; same result as
	 * {@code new Xoroshiro128PlusPlus(RandomSupport.upgradeSeedTo128bit(seed))}.
	 */
	@Overwrite
	public void setSeed(final long seed) {
		long lo = seed ^ RandomSupport.SILVER_RATIO_64;
		long hi = lo + RandomSupport.GOLDEN_RATIO_64;
		((ReseedableXoroshiro)this.randomNumberGenerator)
			.fasterrandom$reseed(RandomSupport.mixStafford13(lo), RandomSupport.mixStafford13(hi));
		if (this.fasterrandom$gaussian != null) {
			this.fasterrandom$gaussian.reset();
		}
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

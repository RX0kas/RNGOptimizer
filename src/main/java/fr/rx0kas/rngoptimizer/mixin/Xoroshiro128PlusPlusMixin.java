package fr.rx0kas.rngoptimizer.mixin;

import fr.rx0kas.rngoptimizer.ReseedableXoroshiro;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Lets {@link XoroshiroRandomSourceMixin} reseed the generator in place instead of allocating a
 * new one on every {@code setSeed}.
 */
@Mixin(Xoroshiro128PlusPlus.class)
public abstract class Xoroshiro128PlusPlusMixin implements ReseedableXoroshiro {
	@Shadow
	private long seedLo;

	@Shadow
	private long seedHi;

	/** Same logic as the {@code Xoroshiro128PlusPlus(long, long)} constructor. */
	@Override
	public void rngoptimizer$reseed(final long seedLo, final long seedHi) {
		if ((seedLo | seedHi) == 0L) {
			this.seedLo = RandomSupport.GOLDEN_RATIO_64;
			this.seedHi = RandomSupport.SILVER_RATIO_64;
		} else {
			this.seedLo = seedLo;
			this.seedHi = seedHi;
		}
	}
}

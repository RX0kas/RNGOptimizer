package fr.rx0kas.rngoptimizer.worldgen.mixin;

import fr.rx0kas.rngoptimizer.worldgen.WorldgenDumper;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin {
	@Unique
	private boolean rngoptimizer$dumped;

	/** First tick: nothing has been ticked yet, so the chunks are exactly as generated. */
	@Inject(method = "tickServer", at = @At("HEAD"), cancellable = true)
	private void rngoptimizer$dumpOnFirstTick(final BooleanSupplier haveTime, final CallbackInfo ci) {
		if (this.rngoptimizer$dumped || !WorldgenDumper.isEnabled()) {
			return;
		}

		this.rngoptimizer$dumped = true;
		MinecraftServer server = (MinecraftServer)(Object)this;
		WorldgenDumper.dump(server);
		server.halt(false);
		ci.cancel(); // do not run the tick: the world must not change before shutdown
	}
}

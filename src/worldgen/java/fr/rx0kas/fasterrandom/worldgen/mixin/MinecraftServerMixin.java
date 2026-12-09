package fr.rx0kas.fasterrandom.worldgen.mixin;

import fr.rx0kas.fasterrandom.worldgen.WorldgenDumper;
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
	private boolean fasterrandom$dumped;

	/** First tick: nothing has been ticked yet, so the chunks are exactly as generated. */
	@Inject(method = "tickServer", at = @At("HEAD"), cancellable = true)
	private void fasterrandom$dumpOnFirstTick(final BooleanSupplier haveTime, final CallbackInfo ci) {
		if (this.fasterrandom$dumped || !WorldgenDumper.isEnabled()) {
			return;
		}

		this.fasterrandom$dumped = true;
		MinecraftServer server = (MinecraftServer)(Object)this;
		WorldgenDumper.dump(server);
		server.halt(false);
		ci.cancel(); // do not run the tick: the world must not change before shutdown
	}
}

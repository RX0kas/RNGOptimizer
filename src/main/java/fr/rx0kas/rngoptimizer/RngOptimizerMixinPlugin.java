package fr.rx0kas.rngoptimizer;

import java.util.List;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Start the game with {@code -Drngoptimizer.disableMixins=true} to load the mod without applying
 * any of its mixins, so the random number code is exactly vanilla. Used by the world generation
 * parity check to produce the vanilla reference in the same environment as the modded run.
 */
public final class RngOptimizerMixinPlugin implements IMixinConfigPlugin {
	public static final String DISABLE_PROPERTY = "rngoptimizer.disableMixins";
	private static final Logger LOGGER = LoggerFactory.getLogger("rngoptimizer");

	private boolean disabled;

	@Override
	public void onLoad(final String mixinPackage) {
		this.disabled = Boolean.getBoolean(DISABLE_PROPERTY);
		if (this.disabled) {
			LOGGER.warn("RNG Optimizer mixins are DISABLED (-D{}=true): random number generation is vanilla", DISABLE_PROPERTY);
		}
	}

	@Override
	public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
		return !this.disabled;
	}

	@Override
	public @Nullable String getRefMapperConfig() {
		return null;
	}

	@Override
	public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
	}

	@Override
	public @Nullable List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
	}

	@Override
	public void postApply(final String targetClassName, final ClassNode targetClass, final String mixinClassName, final IMixinInfo mixinInfo) {
	}
}

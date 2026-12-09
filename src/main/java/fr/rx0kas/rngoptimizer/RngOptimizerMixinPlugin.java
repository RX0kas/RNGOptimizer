package fr.rx0kas.rngoptimizer;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.jspecify.annotations.Nullable;
import org.objectweb.asm.tree.ClassNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import net.fabricmc.loader.api.FabricLoader;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.extensibility.IMixinConfig;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Decides which of RNG Optimizer's mixins are applied.
 *
 * <ul>
 *   <li><b>Compatibility:</b> our mixins replace whole methods ({@code @Overwrite}), which breaks any
 *       other mod that injects into those methods. So when another mod's mixins also target one of
 *       our classes, the corresponding optimization is skipped and that class stays vanilla for
 *       that mod. Example: AsyncParticles uses {@code LegacyRandomSource} from several threads and
 *       patches vanilla's thread check; our single-threaded version would be both incompatible and
 *       incorrect there.
 *       <br>Mixin asks {@link #shouldApplyMixin} while preparing each config, so our config has a very
 *       high {@code "priority"} in {@code rngoptimizer.mixins.json}: it is prepared after every other
 *       config, whose targets are then known.</li>
 *   <li><b>Testing:</b> {@code -Drngoptimizer.disableMixins=true} applies none of our mixins, so the
 *       random number code is exactly vanilla. Used by the world generation parity check.</li>
 * </ul>
 */
public final class RngOptimizerMixinPlugin implements IMixinConfigPlugin {
	public static final String DISABLE_PROPERTY = "rngoptimizer.disableMixins";
	private static final Logger LOGGER = LoggerFactory.getLogger("rngoptimizer");
	private static final String OWN_CONFIG = "rngoptimizer.mixins.json";

	/** Vanilla class → our mixins that must not be applied if another mod also modifies that class. */
	private static final Map<String, List<String>> GUARDED_TARGETS = Map.of(
		"net.minecraft.world.level.levelgen.LegacyRandomSource", List.of("LegacyRandomSourceMixin"),
		"net.minecraft.world.level.levelgen.XoroshiroRandomSource", List.of("XoroshiroRandomSourceMixin", "Xoroshiro128PlusPlusMixin"),
		"net.minecraft.world.level.levelgen.Xoroshiro128PlusPlus", List.of("XoroshiroRandomSourceMixin", "Xoroshiro128PlusPlusMixin")
	);

	/** Fallback if Mixin's internals cannot be inspected: mod id → our mixins it conflicts with. */
	private static final Map<String, List<String>> KNOWN_CONFLICTS = Map.of(
		"asyncparticles", List.of("LegacyRandomSourceMixin")
	);

	private boolean disabled;
	private @Nullable Set<String> skippedMixins;

	@Override
	public void onLoad(final String mixinPackage) {
		this.disabled = Boolean.getBoolean(DISABLE_PROPERTY);

		if (this.disabled) {
			LOGGER.warn("RNG Optimizer mixins are DISABLED (-D{}=true): random number generation is vanilla", DISABLE_PROPERTY);
		}
	}

	@Override
	public boolean shouldApplyMixin(final String targetClassName, final String mixinClassName) {
		if (this.disabled) {
			return false;
		}

		if (this.skippedMixins == null) {
			this.skippedMixins = findMixinsToSkip();
		}

		return !this.skippedMixins.contains(simpleName(mixinClassName));
	}

	/** Our mixins whose target class is also targeted by another mod's mixin config. */
	private Set<String> findMixinsToSkip() {
		Set<String> skipped = new HashSet<>();
		List<IMixinConfig> others;
		try {
			others = preparedConfigs();
		} catch (ReflectiveOperationException | RuntimeException e) {
			// Mixin internals changed: fall back to the mods we know about.
			LOGGER.warn("Could not inspect other mods' mixins ({}); using the list of known incompatible mods", e.toString());
			KNOWN_CONFLICTS.forEach((modId, mixins) -> {
				if (FabricLoader.getInstance().isModLoaded(modId) && skipped.addAll(mixins)) {
					LOGGER.warn("{} is installed: RNG Optimizer skips {} for compatibility", modId, mixins);
				}
			});
			return skipped;
		}

		for (IMixinConfig config : others) {
			if (config.getName().equals(OWN_CONFIG)) {
				continue;
			}

			for (String other : config.getTargets()) {
				String target = other.replace('/', '.');
				List<String> mixins = GUARDED_TARGETS.get(target);
				if (mixins != null && skipped.addAll(mixins)) {
					LOGGER.warn(
						"{} also modifies {}: RNG Optimizer leaves it vanilla for compatibility (skipping {})",
						config.getName(), simpleName(target), mixins
					);
				}
			}
		}

		return skipped;
	}

	/**
	 * The mixin configs Mixin is preparing in this batch. Mixin removes configs from
	 * {@code Mixins.getConfigs()} as soon as it selects them, so the only place they can be found
	 * is the processor's pending list. Ours is prepared last (see the class comment), so every
	 * other config in it is already prepared and knows its targets.
	 */
	private static List<IMixinConfig> preparedConfigs() throws ReflectiveOperationException {
		Object transformer = MixinEnvironment.getCurrentEnvironment().getActiveTransformer();
		Field processorField = transformer.getClass().getDeclaredField("processor");
		processorField.setAccessible(true);
		Object processor = processorField.get(transformer);
		Field pendingField = processor.getClass().getDeclaredField("pendingConfigs");
		pendingField.setAccessible(true);
		List<IMixinConfig> configs = new ArrayList<>();
		for (Object config : (List<?>)pendingField.get(processor)) {
			configs.add((IMixinConfig)config);
		}

		return configs;
	}

	@Override
	public void acceptTargets(final Set<String> myTargets, final Set<String> otherTargets) {
		// Safety net: a config prepared after ours (higher priority) was not seen by findMixinsToSkip.
		for (String other : otherTargets) {
			String target = other.replace('/', '.');
			List<String> mixins = GUARDED_TARGETS.get(target);
			if (mixins != null && this.skippedMixins != null && !this.skippedMixins.containsAll(mixins) && myTargets.contains(other)) {
				LOGGER.error("Another mod modifies {} too late for RNG Optimizer to step aside; please report this incompatibility", simpleName(target));
			}
		}
	}

	private static String simpleName(final String className) {
		return className.substring(className.lastIndexOf('.') + 1);
	}

	@Override
	public @Nullable String getRefMapperConfig() {
		return null;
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

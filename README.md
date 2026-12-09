# RNG Optimizer

Optimizes Minecraft's random number generator for better performance, with **100% vanilla-identical
results**: same seeds, same worlds, same loot.

- **Minecraft:** 26.1 – 26.4 (the random number code is identical across these versions)
- **Loader:** Fabric (Fabric API not required)
- **Side:** client, server, or both

## What it changes

All changes are made with mixins and produce exactly the same numbers as vanilla.

| Mixin | Change |
|---|---|
| `LegacyRandomSourceMixin` | The seed is a plain `long` instead of an `AtomicLong`, so `next()` no longer does an atomic compare-and-swap on every call. The gaussian helper is created on first use instead of in every constructor. |
| `XoroshiroRandomSourceMixin` | Same lazy gaussian helper. `setSeed` reseeds the existing generator instead of allocating a new one (world generation reseeds hundreds of times per chunk). |
| `Xoroshiro128PlusPlusMixin` | Adds the in-place reseed used above. |

Vanilla uses the compare-and-swap only to crash when two threads use the same `LegacyRandomSource`;
that check is removed.

## Compatibility with other mods

These mixins replace whole methods, which would break another mod that also modifies them. So at
startup, if another mod's mixins target one of these classes, RNG Optimizer leaves that class vanilla
and logs which mod caused it, e.g.:

```
asyncparticles-common.mixins.json also modifies LegacyRandomSource: RNG Optimizer leaves it vanilla for compatibility
```

The other optimizations stay active. This matters for mods like AsyncParticles, which use
`LegacyRandomSource` from several threads: the single-threaded optimization would not be correct there.

## Development

| Command | What it does |
|---|---|
| `./gradlew build` | Builds the mod and runs the unit tests. |
| `./gradlew test` | `VanillaParityTest`: the patched generators must produce the same sequences as reference values recorded from the unmodified game. |
| `./gradlew checkWorldgenParity` | Generates the same world on a real dedicated server with vanilla RNG (twice, as a control) and with the mod, then compares every chunk (blocks, biomes, block entities, structures, entities) in the Overworld, the Nether and the End. Options: `-PworldgenSeed=<seed>`, `-PworldgenRadius=<chunks>`. Takes ~4 minutes. |
| `./gradlew benchmarkVanilla benchmarkPatched` | JMH benchmarks on the real Minecraft classes, vanilla vs. patched. Results in `build/jmh/`. |

Start the game with `-Drngoptimizer.disableMixins=true` to load the mod without applying any of its
mixins (vanilla random number generation).

## License

MIT

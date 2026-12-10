POTASSIUM - SMART FACING FIX

Files changed:
- src/client/java/com/potassium/client/feature/easyplace/util/StateRules.java
- src/client/java/com/potassium/client/feature/easyplace/placement/DependencyManager.java

Changes:
1. Added StateRules.hasPlacementOrientation(), using the existing PLACED property set.
2. Replaced the single hard-coded desiredLook() fallback with desiredLooks().
3. Smart Facing now tries block-specific look rules first, then generic six-direction
   rotations, and 16 yaw steps for ROTATION_16 states.
4. A candidate is accepted only if wouldPlace() simulates the requested state via the
   existing BlockPlaceContext-based placement check.

Comparison with EasyRedstone source:
- EasyRedstone SmartPlacer prioritizes the schematic Hopper facing when selecting a
  support neighbor, then falls back to the nearest non-air support face.
- Potassium already has HopperPlacementHandler and FACING_HOPPER in StateRules.PLACED;
  this patch does not duplicate that special-case logic. It generalizes rotation choice
  for all placement-sensitive properties and validates the result before accepting it.
- This patch changes Smart Facing only. It does not claim to fix SMP server rejection
  or Ghost Blocks, which require separate server-state confirmation / placement sync work.

Build note:
- Project uses Fabric Loom 1.16.3, official Mojang mappings, and Java 21.
- No Gradle wrapper is included in the supplied ZIP; run the build from the tidy
  project directory with a compatible Gradle installation, or add a wrapper.

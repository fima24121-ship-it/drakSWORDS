Katana of Darkness — clean rewrite

Target: Minecraft 1.18.2, Fabric, Java 17.

This is a fresh architecture on a separate rewrite branch; the existing main branch is preserved. Combat state and cooldowns are server-authoritative. The design brief requires the blade to be held upright, with the cannon assembly behind the blade (not attached to its cutting edge), and distinct run / firing / idle poses. The nine visual references must be reattached for exact matching because they are not available in the current working context.

Foundation controls: right-click switches weapon mode; Z starts 10-second shadow run; F performs a forward slash dash; R builds a coin charge; left-click performs melee combo or fires; G triggers siphon; hold X for 3.5 seconds to trigger the rift ultimate.

This first clean commit is a foundation, not a feature-complete release. Advanced animation, custom 3D renderer and textures, true coin/projectile entities, block-safe dash collision, polished VFX choreography, full cutscene/freeze protocol, and in-game balancing/testing remain to be implemented and verified.

GitHub Actions runs gradle clean build --no-daemon on Java 17 and uploads the JAR artifact. A successful CI compile does not replace in-game multiplayer testing.

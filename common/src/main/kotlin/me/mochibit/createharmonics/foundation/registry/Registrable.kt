package me.mochibit.createharmonics.foundation.registry

import me.mochibit.createharmonics.foundation.err
import me.mochibit.createharmonics.foundation.services.PlatformService
import me.mochibit.createharmonics.foundation.services.classScanningService
import me.mochibit.createharmonics.foundation.services.platformService
import net.minecraft.core.Registry
import net.minecraft.resources.ResourceKey

/**
 * Registrable
 *
 * @property registrationOrder the registration order
 * @property targetEnvironment the target environment
 */
interface Registrable {
    /**
     * The registration order priority. Lower values are registered first.
     * Override this property to control registration order relative to other AutoRegistrable implementations.
     * Default is 0, increase the value for registrations that depend on others (e.g., Ponders = 5).
     */
    val registrationOrder: Int
        get() = 0

    /**
     * If set, this registrable will only be executed on the specified environment.
     * Null means "any environment" (default).
     */
    val targetEnvironment: PlatformService.Environment?
        get() = null

    /**
     * Adds
     *
     * @param registry
     */
    fun register(registry: Registry<*>? = null)

    val registryKey: ResourceKey<out Registry<*>>? get() = null
}

/**
 * Registry phase
 * Enum — a fixed set of named constants.
 *
 * @constructor Creates a new RegistryPhase
 */
enum class RegistryPhase {
    /**
     * Pre freeze
     *
     * @constructor Creates a new PRE_FREEZE
     */
    PRE_FREEZE,

    /**
     * Common
     *
     * @constructor Creates a new COMMON
     */
    COMMON
}

/**
 * Auto register
 *
 * @constructor Creates a new AutoRegister
 * @property phase
 */
@Target(AnnotationTarget.CLASS)
@Retention(AnnotationRetention.RUNTIME)
annotation class AutoRegister

@Target(AnnotationTarget.CLASS) @Retention(AnnotationRetention.RUNTIME)
annotation class AutoRegisterPreFreeze

/**
 * Auto registrar
 * Singleton object — a single shared instance.
 *
 * @constructor Creates a new AutoRegistrar
 */
object AutoRegistrar {

    /**
     * Adds the all
     *
     * @param phase
     * @param registry
     */
    fun registerAll(phase: RegistryPhase, registry: Registry<*>? = null) {
        val platform = platformService

        val annotation = when (phase) {
            RegistryPhase.PRE_FREEZE -> AutoRegisterPreFreeze::class.java
            RegistryPhase.COMMON -> AutoRegister::class.java
        }

        classScanningService.getClassesAnnotatedByWithData(annotation)
            .mapNotNull { (clazz, _) -> resolveInstance(clazz) as? Registrable }
            .filter { it.targetEnvironment == null || it.targetEnvironment == platform.environment }
            .filter { it.registryKey == null || it.registryKey == registry?.key() }
            .sortedBy { it.registrationOrder }
            .forEach { it.register(registry) }
    }

    private fun resolveInstance(clazz: Class<*>): Any? =
        runCatching { clazz.getField("INSTANCE").get(null) }
            .onFailure { "INSTANCE failed for ${clazz.name}: ${it.cause ?: it}".err() }
            .recoverCatching { clazz.getDeclaredConstructor().newInstance() }
            .getOrNull()
}
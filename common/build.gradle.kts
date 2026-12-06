import buildsrc.chVersions

plugins {
    id("createharmonics.neoforge-base")
}

val v = chVersions

base.archivesName = "${v.modId}-common-${v.minecraft}"

neoForge {
    version = v.neoForge

    file("src/main/resources/META-INF/accesstransformer.cfg").takeIf { it.exists() }?.let {
        accessTransformers.from(it)
    }
}

repositories {
    exclusiveContent {
        forRepository {
            maven {
                name = "Modrinth"
                url = uri("https://api.modrinth.com/maven")
            }
        }

        filter {
            includeGroup("maven.modrinth")
        }
    }
}

dependencies {

    compileOnly("org.tukaani:xz:1.11")
    compileOnly("org.spongepowered:mixin:0.8.5")

    compileOnly("com.simibubi.create:create-${v.minecraft}:${v.create}:slim") { isTransitive = false }
    compileOnly("net.createmod.ponder:ponder-neoforge:${v.ponder}+mc${v.minecraft}")
    compileOnly("dev.engine-room.flywheel:flywheel-neoforge-api-${v.minecraft}:${v.flywheel}")
    compileOnly("com.tterrag.registrate:Registrate:${v.registrate}")
    compileOnly("mezz.jei:jei-${v.jeiMc}-common-api:${v.jei}")

    compileOnly(files("C:/Users/rynos/Downloads/airwaves-1.21.1-0.0.1-build.126.jar"))
    compileOnly("maven.modrinth:9eGKb6K1:iR08ksVF") // voicechat temp

    api("dev.ryanhcode.sable:sable-common-${v.minecraft}:${v.sable}") {
        exclude("foundry.veil")
        exclude("com.tterrag.registrate")
    }
}

configurations.create("commonJava") {
    isCanBeResolved = false
    isCanBeConsumed = true
}
configurations.create("commonResources") {
    isCanBeResolved = false
    isCanBeConsumed = true
}
artifacts {
    add("commonJava", sourceSets["main"].java.sourceDirectories.singleFile)
    add("commonResources", sourceSets["main"].resources.sourceDirectories.singleFile)
}

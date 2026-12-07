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


dependencies {

    compileOnly("org.tukaani:xz:1.11")
    compileOnly("org.spongepowered:mixin:0.8.5")

    compileOnly("com.simibubi.create:create-${v.minecraft}:${v.create}:slim") { isTransitive = false }
    compileOnly("net.createmod.ponder:ponder-neoforge:${v.ponder}+mc${v.minecraft}")
    compileOnly("dev.engine-room.flywheel:flywheel-neoforge-api-${v.minecraft}:${v.flywheel}")
    compileOnly("com.tterrag.registrate:Registrate:${v.registrate}")
    compileOnly("mezz.jei:jei-${v.jeiMc}-common-api:${v.jei}")

    compileOnly("dev.radioheads.airwaves:airwaves:1.21.1-0.0.1-build.143")
    compileOnly("maven.modrinth:9eGKb6K1:iR08ksVF") // voicechat temp

//    api("dev.ryanhcode.sable:sable-common-${v.minecraft}:${v.sable}") {
//        exclude("foundry.veil")
//        exclude("com.tterrag.registrate")
//    }

    compileOnly ("maven.modrinth:sable:2.0.6+mc1.21.1") {
        exclude(group =  "cc.tweaked", module = "cc-tweaked-1.21.1-forge")
    }

    compileOnly ("maven.modrinth:create-aeronautics:1.3.3+mc1.21.1") {
        exclude(group= "cc.tweaked", module = "cc-tweaked-1.21.1-forge")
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

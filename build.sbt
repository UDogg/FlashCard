import org.scalajs.linker.interface.ModuleKind

ThisBuild / scalaVersion := "3.3.6"
ThisBuild / version      := "2.2.0"
ThisBuild / organization := "io.github.udogg.flashcards"

val upickleVersion = "4.1.0"
val munitVersion   = "1.1.1"

lazy val commonScalacOptions = Seq("-deprecation", "-feature", "-unchecked", "-Wunused:imports")

lazy val root = (project in file("."))
  .aggregate(core.jvm, core.js, crypto, cli, web)
  .settings(
    name           := "flashcards",
    publish / skip := true
  )

/** Domain model, FSRS scheduler, search, statistics, import/export, merge — shared by browser and JVM. */
lazy val core = crossProject(JVMPlatform, JSPlatform)
  .crossType(CrossType.Pure)
  .in(file("core"))
  .settings(
    name := "flashcards-core",
    scalacOptions ++= commonScalacOptions,
    libraryDependencies ++= Seq(
      "com.lihaoyi"   %%% "upickle" % upickleVersion,
      "org.scalameta" %%% "munit"   % munitVersion % Test
    )
  )
  .jvmSettings(
    // an independent ML-KEM implementation to test ours against (tests only, never shipped)
    libraryDependencies += "org.bouncycastle" % "bcprov-jdk18on" % "1.81" % Test
  )

/** Pure-Java vault encryption (AES-256-GCM + PBKDF2-HMAC-SHA256), byte-compatible with the browser. */
lazy val crypto = (project in file("crypto"))
  .settings(
    name             := "flashcards-crypto",
    crossPaths       := false,
    autoScalaLibrary := false,
    javacOptions ++= Seq("--release", "17", "-Xlint:all"),
    libraryDependencies ++= Seq(
      "com.github.sbt" % "junit-interface" % "0.13.3" % Test
    ),
    testOptions += Tests.Argument(TestFrameworks.JUnit, "-q", "-v")
  )

/** Java command-line tool for managing encrypted vaults in the repository. */
lazy val cli = (project in file("cli"))
  .dependsOn(crypto, core.jvm)
  .settings(
    name := "flashcards-cli",
    javacOptions ++= Seq("--release", "17"),
    Compile / mainClass := Some("flashcards.cli.Main"),
    run / fork          := true,
    run / connectInput  := true,
    run / baseDirectory := (ThisBuild / baseDirectory).value,
    libraryDependencies ++= Seq(
      "com.github.sbt" % "junit-interface" % "0.13.3" % Test
    ),
    assembleJar := {
      val log  = streams.value.log
      val cp   = (Compile / fullClasspath).value.map(_.data)
      val out  = target.value / "flashcards-cli.jar"
      val tmp  = target.value / "fat"
      IO.delete(tmp)
      cp.foreach { f =>
        if (f.isDirectory) IO.copyDirectory(f, tmp)
        else IO.unzip(f, tmp, (n: String) => !n.startsWith("META-INF/"))
      }
      // bundle the optimised web app so the jar doubles as the desktop app
      IO.copyDirectory((web / buildSite).value, tmp / "webapp")
      val manifest = new java.util.jar.Manifest()
      manifest.getMainAttributes.put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0")
      manifest.getMainAttributes.put(java.util.jar.Attributes.Name.MAIN_CLASS, "flashcards.cli.Main")
      IO.jar(Path.allSubpaths(tmp).toSeq, out, manifest, None)
      log.info(s"Wrote $out")
      out
    }
  )

/** Scala.js single-page application deployed to GitHub Pages. */
lazy val web = (project in file("web"))
  .enablePlugins(ScalaJSPlugin)
  .dependsOn(core.js)
  .settings(
    name := "flashcards-web",
    scalacOptions ++= commonScalacOptions,
    scalaJSUseMainModuleInitializer := true,
    scalaJSLinkerConfig ~= (_.withModuleKind(ModuleKind.NoModule)),
    libraryDependencies ++= Seq(
      "com.raquo"     %%% "laminar" % "17.2.1",
      "org.scalameta" %%% "munit"   % munitVersion % Test
    ),
    buildSite := {
      val log     = streams.value.log
      val linked  = (Compile / fullLinkJSOutput).value
      val static  = baseDirectory.value / "static"
      val vaults  = (ThisBuild / baseDirectory).value / "vaults"
      val out     = (ThisBuild / baseDirectory).value / "site"
      IO.delete(out)
      IO.copyDirectory(static, out)
      IO.copyFile(linked / "main.js", out / "app.js")
      val vaultFiles = Option(vaults.listFiles()).toSeq.flatten.filter(_.getName.endsWith(".vault.json")).sortBy(_.getName)
      vaultFiles.foreach(f => IO.copyFile(f, out / "vaults" / f.getName))
      val index = vaultFiles.map(f => "\"" + f.getName + "\"").mkString("[", ",", "]")
      IO.write(out / "vaults" / "index.json", index)
      // stamp the service worker so every deploy invalidates the offline cache
      val sw = out / "sw.js"
      IO.write(sw, IO.read(sw).replace("__BUILD__", System.currentTimeMillis().toString))
      log.info(s"Site written to $out (${vaultFiles.size} vault(s))")
      out
    },
    devSite := {
      val log    = streams.value.log
      val linked = (Compile / fastLinkJSOutput).value
      val static = baseDirectory.value / "static"
      val vaults = (ThisBuild / baseDirectory).value / "vaults"
      val out    = (ThisBuild / baseDirectory).value / "site"
      IO.copyDirectory(static, out)
      IO.copyFile(linked / "main.js", out / "app.js")
      val vaultFiles = Option(vaults.listFiles()).toSeq.flatten.filter(_.getName.endsWith(".vault.json")).sortBy(_.getName)
      vaultFiles.foreach(f => IO.copyFile(f, out / "vaults" / f.getName))
      IO.write(out / "vaults" / "index.json", vaultFiles.map(f => "\"" + f.getName + "\"").mkString("[", ",", "]"))
      log.info(s"Dev site written to $out")
      out
    }
  )

lazy val buildSite   = taskKey[File]("Optimised production build of the static site into ./site")
lazy val devSite     = taskKey[File]("Fast development build of the static site into ./site")
lazy val assembleJar = taskKey[File]("Build the runnable fat jar: CLI + desktop app with the bundled web app")

// Scala.js: the markup renderer uses regex look-behind, which needs ES2018.
ThisBuild / scalaJSLinkerConfig ~= (_.withESFeatures(_.withESVersion(org.scalajs.linker.interface.ESVersion.ES2018)))

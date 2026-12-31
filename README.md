# The `aquila` command-line tool

Creates and runs Aquila CMS sites. An Aquila CMS site is a Java website, built with Spring Boot, that has an admin at
`/cms/admin/` in which its content is edited.

The other repositories:

- [`aquila-cms`](https://github.com/Aquila-Dev-HQ/aquila-cms): the platform, the CMS itself.
- [`aquila-page`](https://github.com/Aquila-Dev-HQ/aquila-page): the pages module.
- [`aquila-design`](https://github.com/Aquila-Dev-HQ/aquila-design): the design system module.
- [`aquila-components`](https://github.com/Aquila-Dev-HQ/aquila-components): the components module, ready-made blocks for pages.
- [`aquila-demo`](https://github.com/Aquila-Dev-HQ/aquila-demo): a complete site using the platform and the pages module.
- [`aquila-cms-docs`](https://github.com/Aquila-Dev-HQ/aquila-cms-docs): the source of the documentation site.

Licence: Apache License 2.0 (see [`LICENSE`](LICENSE)).

**The documentation is at <https://docs.aquila-cms.dev>.** This file says how to install the tool and how to work on
it; the rest is there.

## Install it

```
curl -fsSL https://github.com/Aquila-Dev-HQ/aquila-cli/releases/latest/download/install.sh | sh
```

Then create a site and run it:

```
aquila new my-site
cd my-site
aquila run
```

The site is at `http://localhost:8080/` and its admin at `http://localhost:8080/cms/admin/`. The first run takes a few
minutes, because it downloads Maven (the build tool) and the libraries of the site.

### What you need

- **Linux.** Version 0.1.0 is tested there. See [Systems](#systems) for macOS and Windows.
- **A JDK, version 25 or newer.** Set `JAVA_HOME` to it, or have its `java` on your `PATH`; `JAVA_HOME` wins.
- **For the install script:** `curl` or `wget`, `sha256sum` or `shasum`, and `unzip`. Without `unzip` it uses the `jar`
  program of the JDK.
- **The network**, to install the tool and the first time a site is built. The packages a new site needs, Aquila's own
  among them, come from [Maven Central](https://central.sonatype.com/namespace/dev.aquila-cms), the public store of Java
  libraries. Maven keeps them in `~/.m2`, so later builds do not download them again.

You need not install Maven or Node.

What the install script does, how to check it yourself, how to choose the folders or a version, how to upgrade and how
to remove the tool: [Installation](https://docs.aquila-cms.dev/start/installation).

## The commands

```
Usage: aquila [-hV] [--debug] [COMMAND]
Creates and runs Aquila CMS sites.
      --debug     Show the stack trace if the tool itself fails.
  -h, --help      Show this help message and exit.
  -V, --version   Print version information and exit.
Commands:
  new   Create a site in a new folder.
  run   Run the site in this folder.
  help  Display help information about the specified command.
```

`aquila help new` and `aquila help run` show the options of a command, as `aquila new --help` and `aquila run --help`
do.

Every option of the two commands, the exit codes and the errors: [The `aquila`
command](https://docs.aquila-cms.dev/reference/cli). What `aquila new` writes: [What a site
contains](https://docs.aquila-cms.dev/start/site-layout). What the tool does not do yet: [What 0.1.0 does not do
yet](https://docs.aquila-cms.dev/start/introduction#what-0-1-0-does-not-do-yet).

## What the tool ships

The tool's jar contains picocli, spring-security-crypto, commons-logging and SnakeYAML, all under the Apache License
2.0. The `mvnw` and `mvnw.cmd` of a generated site are the scripts of the Apache Maven Wrapper, under the same licence.

## Systems

| System | Version 0.1.0 |
|---|---|
| Linux | Supported. All tests run there, and so do `install.sh`, `aquila new` and `aquila run` |
| Windows with WSL | Counts as Linux: install and use the tool inside WSL |
| macOS | Not tried as a whole. The unit tests pass, but nobody has run `install.sh`, `aquila new` or `aquila run` there |
| Windows | Not supported. There is no install script, and nobody has run `aquila new` or `aquila run` there. Some unit tests of 0.1.0 fail; on the `main` branch they pass, with seven skipped that do not fit Windows |

The zip has a launcher for Windows (`aquila.bat`), and a new site has the Windows script of the Maven Wrapper
(`mvnw.cmd`). Neither has been tried.

## Working on the tool

This section is for people who change the tool itself. To use it, [install it](#install-it).

You need a JDK 25 or newer, and Maven (the command is `mvn`; version 3.10 is the one in use here). Run these in this
folder:

```
mvn -q clean test       # the unit tests (*Test), a few seconds
mvn -q clean verify     # those, then the slow tests (*IT)
```

The `*IT` tests create real sites, build them and start them. Maven downloads the Aquila packages for them from Maven
Central, so you need the network but not the source of the platform. The whole takes a few minutes, and longer the first
time. The tests start sites on a free port; to choose it, add `-Daquila.test.port=8082`.

To use your own build as the `aquila` command:

```
./install-local.sh
```

It needs `bash` and `unzip`. It builds the tool without running the tests, unpacks it into `~/.aquila/cli` and makes the
link `~/.local/bin/aquila`. These are the folders of `install.sh`, so it replaces an installed release. Run it again
after a change. To go back to the release, run the [install command](#install-it).

### Against an unreleased platform or pages module

`src/main/resources/catalogue.properties` names the versions of Aquila and its modules that new sites get. While they
are released versions, you need nothing more. To try a version that is not on Maven Central, you have to build it
yourself. Have the three repositories side by side:

```
some-folder/
  aquila-cms/     the platform
  aquila-page/    the pages module
  aquila-cli/     this tool
```

1. Put the versions in the `pom.xml` of `aquila-cms` and `aquila-page` into `catalogue.properties`. `CatalogueTest` and
   `NewCommandTest` name the versions too, so change them there as well.
2. Build the three in this order, each from its own folder:

   ```
   cd aquila-cms     && mvn -q clean install
   cd ../aquila-page && mvn -q clean install
   cd ../aquila-cli  && mvn -q clean install
   ```

   `mvn install` puts the built packages into `~/.m2`, where the sites find them. These builds also download Node, for
   the admin. `./build-with-platform.sh`, run in this folder, does the three in one go. If the other two folders are
   elsewhere, set `AQUILA_CMS_DIR` and `AQUILA_PAGE_DIR` to them.
3. Run `./install-local.sh`.

After a change to the platform or the pages module, build it again. For one site on another version of the platform,
`aquila new --aquila-version=<version>` is enough: it leaves the catalogue and the versions of the modules alone.

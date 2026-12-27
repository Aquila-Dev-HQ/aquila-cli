# The `aquila` command-line tool

Creates and runs Aquila CMS sites. An Aquila CMS site is a Java website, built with Spring Boot, that has an admin at
`/cms/admin/` in which its content is edited.

The other repositories:

- [`aquila-cms`](https://github.com/Aquila-Dev-HQ/aquila-cms): the platform, the CMS itself.
- [`aquila-page`](https://github.com/Aquila-Dev-HQ/aquila-page): the pages module.
- [`aquila-demo`](https://github.com/Aquila-Dev-HQ/aquila-demo): a complete site using the platform and every module.
- [`aquila-cms-docs`](https://github.com/Aquila-Dev-HQ/aquila-cms-docs): the documentation site (only a starting point so far).

Licence: Apache License 2.0 (see [`LICENSE`](LICENSE)).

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

### What the install script does

It looks for Java 25, downloads the latest release from GitHub and compares it with its checksum. If something is wrong,
it says so and installs nothing. Otherwise:

- the tool goes into the folder `~/.aquila/cli`;
- the link `~/.local/bin/aquila` is made, which points to it. If something else has that name already, the script leaves
  it alone and tells you how to start the tool without the link.

If `~/.local/bin` is not on your `PATH`, the script prints the line to add to your shell's profile. It does not change
the profile itself. It needs no administrator rights: do not run it as root.

**To upgrade**, run the same command again.

These environment variables change what it does:

| Variable | Meaning | Default |
|---|---|---|
| `AQUILA_VERSION` | The version to install, such as `0.1.0` | the latest |
| `AQUILA_HOME` | The folder of the tool, as a full path. It must be new, empty, or hold the tool already | `~/.aquila/cli` |
| `AQUILA_BIN` | The folder of the link, as a full path | `~/.local/bin` |

Put them before `sh`, not before `curl`:

```
curl -fsSL https://github.com/Aquila-Dev-HQ/aquila-cli/releases/latest/download/install.sh | AQUILA_VERSION=0.1.0 sh
```

If you chose other folders, give them again when you upgrade.

### Check it yourself

To read the script before it runs, download it first:

```
curl -fsSLO https://github.com/Aquila-Dev-HQ/aquila-cli/releases/latest/download/install.sh
less install.sh
sh install.sh
```

Or do without the script. Download the tool and its checksum, and compare them:

```
curl -fsSLO https://github.com/Aquila-Dev-HQ/aquila-cli/releases/latest/download/aquila-cli.zip
curl -fsSLO https://github.com/Aquila-Dev-HQ/aquila-cli/releases/latest/download/aquila-cli.zip.sha256
sha256sum -c aquila-cli.zip.sha256
```

The last command must print `aquila-cli.zip: OK`. (Without `sha256sum`, use `shasum -a 256 -c aquila-cli.zip.sha256`.)
This shows that the download is whole. It does not show who made it, because both files come from the same place. Unpack
the zip into a folder of its own and start the `aquila` in it.

### Remove it

```
rm ~/.local/bin/aquila
rm -r ~/.aquila/cli
```

Use your own folders if you set `AQUILA_HOME` or `AQUILA_BIN`. The sites you created stay, and they work without the
tool.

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

### `aquila new`

```
Usage: aquila new [-h] [--debug] [--admin-user=<user>]
                  [--aquila-version=<version>] [--package=<package>]
                  [--password=<password>] [--with=<module>]... <name>
Create a site in a new folder.
      <name>                The site's name and folder: lower-case letters,
                              digits and hyphens, such as my-site.
      --admin-user=<user>   The user name to log in to the admin with. Default:
                              admin.
      --aquila-version=<version>
                            Build the site on another version of Aquila CMS
                              than the usual one.
      --debug               Show the stack trace if the tool itself fails.
  -h, --help                Show this help.
      --package=<package>   The Java package of the site's classes. Default:
                              com.example.<name without hyphens>.
      --password=<password> The admin's password, at least 8 characters, for
                              scripts. Without it you are asked for one, which
                              keeps it out of your shell's history.
      --with=<module>       Also add this module; may be given more than once.
                              Known: page.
```

It creates the folder `<name>` in the current folder and asks for the admin's password, twice, without showing it:

```
$ aquila new my-site
Password for the admin (at least 8 characters):
The same again:
Created my-site (Aquila CMS 0.1.0)

  cd my-site
  aquila run

Log in to the admin as admin.
```

- **The name** starts with a letter, has only lower-case letters, digits and hyphens, does not end with a hyphen or
  have two in a row, and is at most 50 characters. `my-site` is shown in the admin as "My Site".
- **The package.** If the name without hyphens is a reserved word in Java (`new`, `class`, …), give `--package`.
- **The password** has at least 8 characters and at most 72 bytes (a letter such as `é` counts as two or more). You
  get three tries to type the same one twice. With `--password` you are not asked; write it
  `--password=<password>`, with the `=`, if it begins with `-`. When there is no terminal to ask in, as in a script,
  `--password` is required. Only a hash of the password is stored.
- **The folder** must not exist yet, or be empty. If something is wrong, nothing is created; if writing the site fails
  half-way, what was written is removed.
- It does not run `git init`. The site has a `.gitignore`.

### `aquila run`

```
Usage: aquila run [-h] [--debug] [--port=<n>]
Run the site in this folder.
      --debug      Show the stack trace if the tool itself fails.
  -h, --help       Show this help.
      --port=<n>   The port to run on. Default: the one in the site's
                     application.yml, or else 8080.
```

Run it in a site's folder, or any folder below it. It starts the site with the site's own Maven Wrapper
(`./mvnw spring-boot:run`), so you see Maven's and the site's output as it is. When the site answers, the tool says:

```
my-site is running
  site:   http://localhost:8080/
  admin:  http://localhost:8080/cms/admin/
Press Ctrl-C to stop.
```

Ctrl-C stops the site and the tool.

**Which port.** The first of these that is there:

1. `--port`;
2. the environment variable `SERVER_PORT`;
3. `server.port` in `src/main/resources/application.yml` (the part of the file that is not for a Spring profile);
4. 8080.

The tool reads no other file. A port set somewhere else, such as in an `application.properties` or a profile's file,
is not seen by the tool, which then looks for the site on the wrong port and never says that it is running. `--port`
settles it.

If the port is taken, the tool says so at once and names a free one:
`Port 8080 is in use. Try: aquila run --port 8081`.

**"Using generated security password".** Spring Boot prints this line, with a random password, while the site starts.
It is **not** the admin's password, and Aquila does not use it. Log in with the password you chose.

**Do not end the tool with `kill -9`.** It then has no chance to stop the site, which goes on running and keeps its
port. Find the site's process (on Linux, `ss -ltnp` shows which one holds the port) and end it.

### Exit codes and errors

| Code | Meaning |
|---|---|
| 0 | It worked. For `aquila run`: you stopped the site |
| 1 | A fault in the tool itself. Add `--debug` to see the stack trace |
| 2 | A mistake in what you typed or where you typed it; the message says which |

When the site ends by itself or does not start, `aquila run` exits with the site's exit code (which may also be 1 or 2),
and the reason is in the lines above.

**"Maven could not get the Aquila packages."** `aquila run` usually ends with this line when Maven looked for a package
of Aquila and did not get it:

```
Maven could not get the Aquila packages. Check the network and the Aquila versions in pom.xml, then try: ./mvnw -U compile
```

Check these:

1. **The network.** Can this machine open `https://repo.maven.apache.org/maven2/`? If you reach the internet through a
   proxy, or your company has a package server of its own, Maven has to be told so in `~/.m2/settings.xml`.
2. **The versions** in the site's `pom.xml`: the one in `<parent>`, `aquila.version`, and those of the modules, such as
   `aquila-page.version`. Each must be a version that
   [Maven Central has](https://central.sonatype.com/namespace/dev.aquila-cms).

Then run `./mvnw -U compile` in the site's folder. When Maven has not found a package, it remembers that for a day and
does not look again; `-U` makes it look. When that works, `aquila run` does too.

## What a new site contains

```
my-site/
  pom.xml                               the libraries the site uses (Maven's project file)
  mvnw, mvnw.cmd, .mvn/                 the Maven Wrapper: it downloads Maven, so you need not install it
  src/main/java/com/example/mysite/     Application.java, which starts the site
  src/main/resources/application.yml    the settings, with the hash of the admin's password
  src/main/resources/db/migration/      empty: your SQL files, which make your tables, go here
  src/main/resources/static/index.html  a welcome page with a link to the admin
  src/test/java/com/example/mysite/     one test: the site starts
  README.md
  .gitignore
```

- **No content type and no front end.** The admin starts out with nothing to edit. The site's `README.md` shows how to
  add the first content type. The welcome page is a placeholder for your own.
- **The data** is in an H2 database, a file in the folder `data` inside the site, with the uploaded files beside it.
  Delete the folder to start afresh. (`data` is made in the folder the site is started from: with `java -jar`, that
  is wherever you run the command.)
- **`--with page`** adds the pages module (pages made in the admin, each with an address of its own), a first page
  template in `src/main/resources/templates/pages/content.html` and `README-pages.md`, which says how to use it.
- **The site does not need this tool.** It is an ordinary Maven project: `./mvnw spring-boot:run` starts it (with
  `SERVER_PORT=8082` in front for another port), and `./mvnw package` makes a jar that runs with `java -jar`. Your IDE
  can open it as a Maven project.

## What the tool ships

The tool's jar contains picocli, spring-security-crypto, commons-logging and SnakeYAML, all under the Apache License
2.0. The `mvnw` and `mvnw.cmd` of a generated site are the scripts of the Apache Maven Wrapper, under the same licence.

## Systems

| System | Version 0.1.0 |
|---|---|
| Linux | Supported. All tests run there, and so do `install.sh`, `aquila new` and `aquila run` |
| Windows with WSL | Counts as Linux: install and use the tool inside WSL |
| macOS | Not tried as a whole. The unit tests pass, but nobody has run `install.sh`, `aquila new` or `aquila run` there |
| Windows | Not supported. Ten of the unit tests fail and there is no install script |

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

## Not here yet

- Support for Windows, and a trial on macOS (see [Systems](#systems)).
- Commands that write code (such as a new content type), and one that adds a module to a site that already exists (the
  site's `README.md` says how to do that by hand).
- A single Aquila version that picks matching versions of every module.
- Restarting the site when a file changes.
- A front end for a new site.
- Modules other than `page`, and Gradle: a site is a Maven project.

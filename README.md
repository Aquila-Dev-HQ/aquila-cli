# The `aquila` command-line tool

Creates and runs Aquila CMS sites. An Aquila CMS site is a Java website, built with Spring Boot, that has an admin at
`/cms/admin/` in which its content is edited.

The other repositories:

- [`aquila-cms`](https://github.com/Aquila-Dev-HQ/aquila-cms): the platform, the CMS itself.
- [`aquila-page`](https://github.com/Aquila-Dev-HQ/aquila-page): the pages module.
- [`aquila-demo`](https://github.com/Aquila-Dev-HQ/aquila-demo): a complete site using the platform and every module.
- [`aquila-cms-docs`](https://github.com/Aquila-Dev-HQ/aquila-cms-docs): the documentation site (only a starting point so far).

Licence: Apache License 2.0 (see [`LICENSE`](LICENSE)).

```
aquila new my-site
cd my-site
aquila run
```

**Aquila is not published yet.** There is no release to download and its packages are not on Maven Central, so for now
you build it all from source, as described below.

## What you need

To use the tool and the sites it creates:

- **A JDK, version 25 or newer.** Set `JAVA_HOME` to it, or have its `java` on your `PATH`; `JAVA_HOME` wins.
- **The network** the first time a site is built: the site's Maven Wrapper downloads Maven, and Maven downloads the
  libraries. Building Aquila from source downloads too: Maven's plugins and libraries, and Node for the admin.

To build Aquila from source, also:

- **Maven** (Java's usual build tool; the command is `mvn`). Version 3.10 is the one in use here.
- A Unix shell with `bash` and `unzip`, for `install-local.sh`.

Node is not needed: where a build wants it, it downloads its own.

## Build it from source

You need the folders of three repositories side by side:

```
some-folder/
  aquila-cms/     the platform
  aquila-page/    the pages module
  aquila-cli/     this tool
```

Build them in this order, each from its own root folder:

```
cd aquila-cms  && mvn -q clean install
cd ../aquila-page && mvn -q clean install
cd ../aquila-cli  && mvn -q clean install
```

`mvn install` puts the built packages into your local Maven repository (`~/.m2`), which is where the sites you create
find Aquila. So after a change to the platform or the pages module, build it again. `./build-with-platform.sh`, run
in this folder, does the three builds in one go. If the other two folders are elsewhere, set `AQUILA_CMS_DIR` and
`AQUILA_PAGE_DIR` to them.

Then install the command:

```
./install-local.sh
```

It builds the tool (without running the tests), unpacks it into `~/.aquila/cli` and makes the link
`~/.local/bin/aquila`. If `~/.local/bin` is not on your `PATH`, the script says so: add it, or open a new login shell.
Run the script again after a change to the tool.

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
Created my-site (Aquila CMS 0.1.0-SNAPSHOT)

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
and the reason is in the lines above. If Maven could not find the Aquila packages, it adds
`Aquila is not published yet: build it from source first (see the aquila-cli README).`: that is
[the build above](#build-it-from-source).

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

## Windows and macOS

The tool has only been run on Linux. The launcher for Windows (`aquila.bat`), the Windows Maven Wrapper (`mvnw.cmd`)
and the Windows part of `aquila run` are written but have never been tried, and nothing has been tried on macOS.
`install-local.sh` is a shell script, with no Windows version.

## Working on the tool

Run these in this folder:

```
mvn -q clean test       # the unit tests (*Test), a few seconds
mvn -q clean install    # those, then the slow tests (*IT), and installs the jar
```

The `*IT` tests create real sites, build them and start them, so they need the platform and the pages module in `~/.m2`
(see [above](#build-it-from-source)), and the network on a machine that has not built a site before. A whole
`mvn clean install` takes about two minutes once everything is downloaded. The tests start sites on a free port; to
choose it, add `-Daquila.test.port=8082`.

## Not here yet

- A release, and the packages on Maven Central. The install script `install.sh` is in this repository, but it works only
  once the first release exists.
- Commands that write code (such as a new content type), and one that adds a module to a site that already exists (the
  site's `README.md` says how to do that by hand).
- A single Aquila version that picks matching versions of every module.
- Restarting the site when a file changes.
- A front end for a new site.
- Modules other than `page`, and Gradle: a site is a Maven project.

A module adds something to the CMS. The pages module gives the site pages with addresses of their own, written in the
admin. Adding it takes two edits in `pom.xml` and one new file.

**1. Its version**, in `pom.xml` under `<properties>`. It must be one made for Aquila {{aquilaVersion}}.

```xml
<aquila-page.version>{{pagesVersion}}</aquila-page.version>
```

**2. The module itself**, in `pom.xml` under `<dependencies>`:

```xml
<dependency>
  <groupId>dev.aquila-cms</groupId>
  <artifactId>aquila-page</artifactId>
  <version>${aquila-page.version}</version>
</dependency>
```

**3. A template file**, the HTML that a page is drawn with. Without one no page can be made. It is a file in
`src/main/resources/templates/pages/` with at least one `<aquila:slot name="…"/>`, the place where the content of a page
goes. The smallest useful one, as `src/main/resources/templates/pages/content.html`:

```html
<!DOCTYPE html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head>
  <meta charset="UTF-8">
  <title th:text="${page.title}">Page title</title>
</head>
<body>
  <main><aquila:slot name="content"/></main>
</body>
</html>
```

Restart the site. In the admin, first make a template under Templates: choose the file `pages/content`, add a slot with
the key `content` and allow the block "Rich text" in it. Then make a page under Pages, and publish it.

`aquila new other-site --with page` makes a new site with all of this in it, and a `README-pages.md` that says more.
The whole of the module is described at [Pages](https://docs.aquila-cms.dev/pages/overview).

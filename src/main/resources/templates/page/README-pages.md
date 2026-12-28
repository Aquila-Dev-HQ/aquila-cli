# Pages

This site has the pages module, `aquila-page`. A page is written in the admin and answers at its own address, such as
`/about`. It is drawn by an HTML file of the site. This file is a first look; the whole of the module is described at
[Pages](https://docs.aquila-cms.dev/pages/overview).

| Word | What it is | Where it is made |
|---|---|---|
| Template file | An HTML file in `src/main/resources/templates/pages/`, with slots in it | in the code |
| Slot | A place in the file where blocks go: `<aquila:slot name="content"/>` | in the code |
| Block | A piece of a page. The module brings one, "Rich text" | in the code |
| Template | A name for a template file, and the blocks that each of its slots allows | in the admin |
| Page | A title, a template, and blocks in the template's slots | in the admin |

## Your first page

There is one template file, `src/main/resources/templates/pages/content.html`, with one slot, `content`. Start the site
and open the admin. First make a template, because a page needs one:

1. Choose Templates, then New.
2. Give it a name, such as "Content page", and choose the file `pages/content`.
3. Under Slots, press Add and type the key `content`.
4. In that slot, under "Blocks allowed in this slot", press Add and choose "Rich text".
5. Save.

Then the page:

1. Choose Pages, then New.
2. Type a title and choose the template.
3. In the slot, use "Add block" to add a rich text, and write something.
4. Save, then publish.

The page is now at `/` followed by its slug, for example `/about`.

## Good to know

- **The home page.** Tick "Home page?" on a page and publish it: it answers at `/`, in place of the welcome page in
  `src/main/resources/static/index.html`.
- **Your own addresses win.** If a controller of yours answers at the same address, the page is not shown.
- **Another layout** is another file in `templates/pages/`, with a template for it in the admin. A file may have several
  slots, each with its own name (lower-case letters, digits and hyphens).

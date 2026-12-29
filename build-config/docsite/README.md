# How to write a page

The documentation is a Writerside module in `docs/`. Its pages are XML topics in `docs/topics/SECTION/`. The rules are in
[STYLE.md](STYLE.md). You need Python 3 and nothing else to write and check a page; run all commands from the repository root.

## Write one page

1. Find the page in `PAGES.tsv`: `id`, `file`, `kind`, `title`. Create `docs/topics/FILE` from the template in STYLE.md 11.1.
2. Take code and data from `aether-datafixers-examples/src/test`. To add a sample, write the class, its data files, and a test
   that asserts the result, all below `examples/docs` and `resources/docs`. Samples that need Spring Boot or the command-line
   tool stand the same way in the test sources of these modules. Mark the part to show:

   ```java
   // @start region="howto-rename-field"
   ...
   // @end
   ```

   Then copy it into the module and run the test:

   ```shell
   python3 build-config/docsite/extract-snippets.py PATH/TO/SOURCE.java PATH/TO/data.json
   mvn test -pl aether-datafixers-examples -am
   ```

   In the page: `src="regions/howto-rename-field.java"`, `src="samples/howto/rename-field-before.json"`.
3. Check the page:

   ```shell
   python3 build-config/docsite/check-pages.py --page MG-rename
   ```

   `[gate]` findings must go. `[warn]` findings are questions: correct the page or leave it for a reason you can name. A link to a
   planned page that nobody has written yet is only a warning.
4. Commit the topic, the sample sources, and the extracted files together.

The check takes less than a second, changes nothing, and looks only at the named page, so any number of writers can run it
at the same time. `extract-snippets.py` takes a lock and touches only the snippets of the files you name.

## Commands

| Command, below `build-config/docsite/` | Does |
| --- | --- |
| `check-pages.py --page ID` / `--area A03` | checks one page, or all pages of one writing area (column `stage`) |
| `check-pages.py --measure ID` | prints word, sentence, and link counts of a page |
| `check-pages.py` | checks all pages, the inventory, and every generated file |
| `check-pages.py --complete` | the same, and every planned page must exist and be linked |
| `extract-snippets.py [FILE ...]` | copies samples; without files also deletes stale ones |
| `gen-tree.py` | writes `docs/datafixers.tree` from `PAGES.tsv` and the topics that exist |
| `gen-glossary.py` | writes the glossary page from `docs/cfg/glossary.xml` |
| `build-site.py --out DIR` | builds and checks the whole site; needs the Writerside builder, 5 GB of memory, and a minute |
| `build-javadoc.py --out DIR --jars JARS` | builds one API documentation for all modules and looks up every `%api%` link |
| `COMMAND --self-test` | tests the script itself |

## Who changes what

| Files | Changed by |
| --- | --- |
| `docs/topics/SECTION/*.topic` | the writer of the page |
| `aether-datafixers-examples/src/test/.../docs/**` | the writer of the sample |
| `docs/codeSnippets/**`, `docs/datafixers.tree`, `docs/topics/reference/glossary.topic` | generated, never by hand |
| `PAGES.tsv`, `docs/topics/lib.topic`, `docs/v.list`, `docs/c.list`, `docs/cfg/**`, `glossary-sources.tsv`, `words/`, the scripts | the maintainers of the site: ask, because every page depends on them |

A new page needs a row in `PAGES.tsv` first. Then run `gen-tree.py`. A new version of the library needs `version` in
`docs/v.list` and the instance version in `docs/writerside.cfg`; the check compares them with the Maven build.

## Build the site and the API documentation for upload

Nothing here publishes. Each command writes a folder that a maintainer uploads.

1. Bring the generated files up to date and check everything:

   ```shell
   python3 build-config/docsite/extract-snippets.py
   python3 build-config/docsite/gen-glossary.py
   python3 build-config/docsite/gen-tree.py
   python3 build-config/docsite/check-pages.py --complete
   ```

2. Build the API documentation. Upload the content of `DIR/api` to the address in the variable `api` of `docs/v.list`,
   **before** the site: every class link of the site points there.

   ```shell
   mvn compile dependency:copy-dependencies -DoutputDirectory=DIR/jars -DexcludeGroupIds=de.splatgames.aether.datafixers
   python3 build-config/docsite/build-javadoc.py --out DIR/api --jars DIR/jars
   ```

3. Build the site. Upload the content of `DIR/docs/site` to the address in `web-root` of `docs/cfg/buildprofiles.xml`.

   ```shell
   python3 build-config/docsite/build-site.py --out DIR/docs
   ```

`DIR` is an absolute path outside the repository. Run one site build at a time. While planned pages are missing, the build
fails with REF002 and CNF024, which is correct. To look at such a site, add `--keep`: the command prints the scratch folder,
whose `out/webHelpDATAFIXERS2-all.zip` holds the pages. Unpack it, serve it with `python3 -m http.server`, and delete the folder.

## Common findings

| Finding | Correction |
| --- | --- |
| `markup-schema: unknown element` | the builder would delete the element and its text; use one from STYLE.md 11.2 |
| `code-src: no compiled sample ...` | the region id or data file does not exist in the example tests |
| `code-src: ... run extract-snippets.py` | the source changed after the last extraction |
| `block-intro` | put a sentence before the block |
| `web-description` | the summary has fewer than 70 or more than 160 characters, or another page has the same |
| `word-*` | reword; put identifiers into `<code>` |
| `markup-format: malformed XML` | often an unescaped `<` or `&` |

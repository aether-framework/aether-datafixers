# Documentation site - style and structure standard

This file is the contract for every page in `docs/`. Writers follow it, reviewers measure against it, and the page gate
checks what a script can check. The commands are in [README.md](README.md).

**The reader.** A Java developer whose application changed its data format, and whose users still have old files. They
arrive with one question, scan, and leave when it is answered. They did not come for optics or type theory.

| Mark | Meaning |
| --- | --- |
| `[gate]` | A script checks it. A violation fails the page. |
| `[warn]` | A script reports it. The writer or reviewer decides. |
| no mark | A reviewer checks it. |

If two rules collide, the higher one in this order wins: true, useful, complete for the task, short, uniform.

---

## 1. Principles

1. **Answer first.** The first screen holds what the reader came for: the data, the code, the table. Background comes later.
2. **Start with data, not with types.** Show the old data, the new data, and the code between them.
3. **One page, one question.** Every page is an entry page: it can be finished without following a link.
4. **Silence is a hazard.** A wrong version, type name, or field name often ends without an exception. Every task page
   ends with a check on the *data*, never on "no exception".
5. **One home per fact.** One page explains a fact fully; every other page says at most one sentence and links there. The
   API documentation owns signatures.

---

## 2. Truth

1. Every sample is compiled, and every output shown comes from a test that asserts it.
2. Every statement about behavior can be pointed to a line of code, a test, or a run. The API documentation is not proof.
3. Never name a class, method, option, property, message, or exception that does not exist.
4. The site describes the released version in `%version%` as it is specified. It does not describe defects, does not
   warn about them, shows no workaround, and names no issue number. Report a defect in the issue tracker instead.
5. State only what is certain. If an outcome is specified only in part, write the certain part: "the value is not
   overwritten".
6. A design limit is not a defect. State it openly where the reader would expect otherwise:
   - Migrations only go forward.
   - A fix is bound to the data format its ops are made for.
   - The application stores the data version. The library does not. (The command-line tool does it for files.)
   - `Rules.seq` applies all of its rules or none.
   - The ops of a rule decide the format of the result.
7. State data loss where it can happen, on the page itself and not behind a link: an overwritten target, a default for an
   unexpected value, a wrong version, a second run.
8. Say what happens to a missing field, a value of another type, and data that a rule does not match.
9. Give advice only with a consequence you can show. "Always use defaults" is worse than padding: a default for an
   unexpected value deletes that value.

---

## 3. Structure of the site

| # | Section | Folder | The reader wants to |
| --- | --- | --- | --- |
| 1 | Get started | `get-started` | decide, install, load a first old file, learn step by step |
| 2 | Change your data | `migrations` | write the fixes for a format change |
| 3 | Run it in your application | `operate` | load, store, release, use another format, Spring Boot, or the command line |
| 4 | Test and check | `test` | prove that old data survives |
| 5 | Types, codecs, and optics | `types` | go beyond plain fixes |
| 6 | Reference | `reference` | look something up |

`PAGES.tsv` lists every page with its file, kind, and title. The table of contents is generated from it. A page's title in
the topic is the title in `PAGES.tsv`.

**Order of ideas.** A page uses only ideas of its own step or an earlier one. A later idea gets one plain sentence or a link.

| Step | The reader's question | Idea |
| --- | --- | --- |
| 1 | How do I load this old file? | data version, type reference, one fix, `update` |
| 2 | Where does the version come from, and who saves it? | version field, read before and write after |
| 3 | A third version exists. | a chain of fixes; only the needed ones run |
| 4 | Do I write every rename by hand? | `SchemaDataFix`, `Rules`, a schema with `DSL.remainder()` |
| 5 | The field sits deep inside. | paths, then `Finder` |
| 6 | It did not work. Why? | `DiagnosticContext`, `MigrationReport` |
| 7 | I want a Java record. | codec, `decode` |
| 8 | I need my own traversal or format. | optics, `DynamicOps` |

---

## 4. Words

One word per thing, no synonym for variety. `[warn]`

| Word | Means | Not |
| --- | --- | --- |
| fix | the code that turns one data version into a later one | patch, migration step, data fix |
| rule | a ready-made step inside a fix | rewrite rule |
| fixer | the object that finds and runs the fixes | data fixer, migrator |
| migration | one run of the fixer over a piece of data | upgrade |
| upgrade | a change to a newer version of the *library* | migration |
| data version | the number of the data format. Never "version" alone if it could be read as the library version | schema version |
| type reference | the name of a kind of data, such as `settings` | type, if a Java class could be meant |
| schema | the list of data types at one data version | |
| ops | the adapter for one format library | |

- **Introduce a term** by the situation in the reader's data, then what they do, then the name. "The width sits inside
  `window`. To reach it, chain two finders: ... A finder is a reusable path into the data."
- Put the reader's words and ours together once, in the lead: "Rename a field with `Rules.renameField`." Search finds both.
- "Profunctor", "monad", and "type-theoretic" do not appear.
- The origin of the design gets one neutral sentence on "When to use Datafixers". No comparison with other products.
- **One story:** the settings file of a small text editor (`colorScheme` becomes `theme`, `fontSize`, `window`, `autoSave`,
  `recent`). Another domain only where the task needs it, such as stored documents in Spring Boot. No games.

---

## 5. Page kinds

Leave out a part that has nothing true and specific to say. A heading that exists only because the kind has one is a fault.
Two pages of one kind can look different.

| Kind | Title form | Prose words | Payload | starts within |
| --- | --- | --- | --- | --- |
| `hub` | the section | up to 150 | cards | 40 words |
| `quickstart` | what runs | 250 - 600 | code, data | 100 words |
| `tutorial` | what gets built | 300 - 1,300 | code, data, procedure | 100 words |
| `howto` | imperative verb phrase | 200 - 900 | code, data, procedure | 150 words |
| `concept` | noun phrase or question | 400 - 1,400 | data, table, diagram | 200 words |
| `reference` | the thing listed | 40 per entry | table, definition list | 60 words |
| `troubleshooting` | the area | 150 per symptom | first symptom | 60 words |
| `example` | the example | 400 - 1,000 | code, file table | 150 words |
| `upgrade` | from which to which version | 200 - 1,400 | code, table | 150 words |

More words than the upper bound: split the page `[gate]`. Fewer than the lower bound: check whether something is missing;
do not pad `[warn]`. Code, tables, and cards do not count.

### 5.1 Hub

- One sentence says what the section is good for. Cards name the reader's situations, not our classes.
- No fact that exists nowhere else: search engines do not see the cards.
- At most 14 cards; the spotlight has exactly two `[gate]`.

### 5.2 Quickstart

- One complete file with imports and `main`, the exact output, and one deliberate surprise: the same data with the current
  version comes back unchanged.
- No alternatives, options, or reasons.

### 5.3 Tutorial

- One record grows from part to part. The reader sees the data after every step. No choices.
- Each part starts from code that compiles and ends with it. The complete code stands at the end, collapsed.
- A step group is named after its purpose ("Describe version 2"), not "Step 3".
- One "next" link `[gate]`.

### 5.4 How-to

- First screen: data before, data after, the fix. The title names the change in the reader's data.
- One recommended way. Another way only with the condition that makes it better.
- The edge behavior of this operation: field missing, target exists, wrong type. Show the data for the case that matters.
- Ends with a check on the data.
- A `<procedure>` only if the reader performs several actions in order.

> **Bad:** nine variants to add a field and no recommendation.
> **Good:** "Old settings store `colorScheme`, new ones `theme`." Before, after, rule. "Settings without `colorScheme`
> stay as they are."

### 5.5 Concept

- Answers one "why does it behave like this" that changes a decision. No decision, no page.
- Prediction test: after reading, the reader can tell what happens to a given input.
- Uses the settings record, and compares the two things readers confuse.

> **Bad:** "Rules provide a powerful, composable way to express transformations."
> **Good:** "`Rules.seq` treats its rules as one unit: if one does not match, the data stays as it was. `Rules.seqAll` skips that
> rule and keeps the others." Then one input with both results.

### 5.6 Reference

- Exists where the API documentation is a bad tool: comparing all rules, formats, options, or exit codes.
- Columns hold what differs and what surprises, not the signature. Complete, or it says what is left out.

> **Bad:** `renameField` - "Renames a field." **Good:** what it does to a missing field and to an existing target.

### 5.7 Troubleshooting

- The heading is the message as printed or what the reader observes. "The migration runs and nothing changes" comes first.
- Per symptom: cause, a check that separates the causes, the correction. Likely causes first. A cause without a check is a guess.

### 5.8 Upgrade

- First line: who must act. Then the changes, the most frequent first: how the reader notices it, before, after.

---

## 6. Every paragraph

Apply these tests. A sentence that fails is deleted or made specific.

1. **Swap.** Put another library's name in. Still true? Then it says nothing about ours.
2. **Deletion.** Remove it. Nobody notices? Leave it out.
3. **Opposite.** Would anybody claim the opposite of "robust" or "flexible"? No? Then it is empty.
4. **Question.** Which question does it answer?
5. **Source.** Which line of code or test makes it true?

| Reads as machine-written | Do instead |
| --- | --- |
| the same outline on every page | an outline from the reader's questions |
| "Overview", "Summary", "Best practices", "Next steps" as headings `[gate]` | stop after the last useful sentence |
| powerful, flexible, comprehensive, seamless | what happens to which input |
| a heading every few lines | a heading only where a reader would jump to |
| every variant listed | one way, and when it is wrong |
| a definition by synonyms | situation, action, name |
| a diagram as decoration | data before and after |
| bullets with "**Term:** description" `[gate]` | sentences, or a definition list |
| groups of three, "not X but Y" | say it once, directly |

Write like a colleague who explains it at the desk. Do not over-correct: no forced variety, no hunt for punctuation.

---

## 7. Anatomy of a page

1. **Lead:** 1 to 3 sentences, at most 50 words, before any heading, list, or box `[gate]`. It answers the title. It never
   announces the page ("This page describes ...") `[gate]`.
2. **Payload** (section 5), then the body in chapters.
3. **Closing:** at most one `<seealso>` with 1 to 5 links that the body does not have `[gate]`. Only pages the reader needs
   next; no link for completeness, none to the glossary. Without such a page, leave it out. Install, quickstart, and
   tutorial pages have exactly one link in the category `next`, first `[gate]`. No closing summary.

| Density | Limit | Mark |
| --- | --- | --- |
| Sentence | 25 words; page median 15 | `[gate]`, `[warn]` |
| Paragraph | 4 sentences, 80 words | `[gate]` |
| Paragraphs in a row | 3; one-sentence paragraphs 2 | `[gate]` |
| Prose directly under one heading | 300 words; aim for 80 to 200 | `[gate]` |
| Code on quickstart, tutorial, how-to, and example pages | one block per 300 words | `[gate]` |
| Every list, table, code block, or comparison | follows a `<p>` that says what it shows | `[gate]` |
| Two lists, tables, or boxes in a row | need a paragraph between them | `[gate]` |
| A chapter | has a sentence of its own, not only a block | `[gate]` |
| Concept page | 40 % of the words in paragraphs | `[gate]` |
| Bold | 5 words per run, 10 % of the prose, never a whole sentence | `[gate]` |

---

## 8. Wording

| Rule | Mark |
| --- | --- |
| "You" and the imperative; not "the user", "developers" | `[warn]` |
| No we, our, us, I, let's | `[gate]` |
| Present tense; no "will", "going to" | `[gate]` |
| Active voice, unless the actor does not matter | `[warn]` |
| No simply, just, easy, obviously, clearly, of course, basically, actually, very, really, quite, please, note that, in order to | `[gate]` |
| No currently, now, recently, soon, "in a future release" | `[gate]` |
| No e.g., i.e., etc., via, vs. | `[gate]` |
| No contractions: "do not" | `[gate]` |
| "must" is required, "can" is possible, "might" is uncertain; never "may" | `[gate]` |
| No "this page", "in this section", "as mentioned", "above", "below" | `[gate]` |
| Start from the reader, not "Datafixers allows you to" | `[warn]` |
| Acronyms spelled out at first use unless listed in `words/acronyms.txt` | `[gate]` |
| No exclamation marks, emoji, idioms, jokes | `[gate]` |
| US spelling: behavior, color, serialize | `[gate]` |

Code font is exempt from these checks. **Headings:** sentence case, at most 60 characters and 9 words, unique on the page, no
link, no end punctuation except "?" `[gate]`. The first words carry the topic: not "How to", "Using", "Understanding" `[warn]`.
Two chapter levels; a chapter has no single sub-chapter, and text stands before the first one `[gate]`. Read alone, the headings
tell what the page answers. Troubleshooting headings are literal: up to 110 characters, any case and punctuation.

**Never on a page:** notes to other writers, "not available yet", TODO, plans, working documents, issue numbers `[gate]`.

---

## 9. Data and code

### 9.1 Where it comes from

Java and JSON are never typed into a page `[gate]`. They come from `aether-datafixers-examples/src/test`,
and for Spring Boot and the command line from `src/test` of these modules:

| Source | In the page |
| --- | --- |
| `java/.../examples/docs/**`: lines between `// @start region="howto-rename-field"` and `// @end` | `src="regions/howto-rename-field.java"` |
| `resources/docs/howto/rename-field-before.json`, any file below `resources/docs` | `src="samples/howto/rename-field-before.json"` |

- Region ids are unique over all files, without regard to case; letters, digits, and dashes; no nesting. In YAML, TOML, and
  shell files the marker is `# @start region="..."`, in XML `<!-- @start region="..." -->`.
- `extract-snippets.py` copies them into `docs/codeSnippets/`. Never edit there.
- A test loads the data file and asserts the result. Output is a data file (`output.txt`) that a test compares.
- Up to 15 lines of shell, console, XML, Kotlin, Groovy, YAML, properties, or plain text may be typed, for example
  a command, a dependency, or an error message.

### 9.2 Data before and after

Always `<compare type="top-bottom">` with two blocks `[gate]`. The titles say what the reader sees: `Before` and `After`,
or `Version 1` and `Version 2`.

- The same record on both sides, at most eight fields, only the relevant ones changed.
- The output is what the test asserts, including field order and changed number forms. Do not tidy it.
- Wherever an operation has such a case, show one record that does *not* fit.

### 9.3 Code

| Page | Shows |
| --- | --- |
| Quickstart | one complete file |
| Tutorial | the part that changes, and the complete state at the end |
| How-to | the complete fix or rule; say where it goes and what it assumes ("`GsonOps.INSTANCE` is the format of the data") |
| Concept | the smallest region that shows the behavior, with input and output |
| Reference | at most one line per entry |

- One sample shows one pattern with all its parts, never a lone call without context.
- Readers copy samples into production. No swallowed exception, no shortcut you would not accept in a review.
- After a sample, say what to notice, at most three points. Do not retell the code.
- Every block has a `lang`: `java json yaml toml xml properties kotlin groovy shell console plantuml`, or `plain text` (`plain` is
  unknown to the builder) `[gate]`.
- At most 30 lines on how-to, concept, and reference pages, 70 on the others; longer blocks are `collapsible="true"` with
  a `collapsed-title` `[gate]`.
- Lines up to 80 characters fit the column, 75 inside a procedure step `[warn]`; 100 is the limit, except for printed output `[gate]`.
- No `...`, no line numbers, no `$ ` typed into the code (use `prompt="$"`) `[gate]`. No foo, bar, MyClass `[gate]`.
- Versions and coordinates are variables: `%version%`, `%group%:%core%` `[gate]`. Inside a code block they work only with
  `ignore-vars="false"`.
- Code font is for identifiers, file names, and values, never for emphasis.

---

## 10. Blocks

**Lists.** 2 to 7 items, two levels, at most two sentences per item `[gate]`. All items are sentences with a period or all
fragments without `[warn]`. Numbers only for a sequence. Term and description pairs are a `<deflist>` `[gate]`.

**Procedures.** For actions the reader performs. 2 to 10 steps, one action each, at most 60 words and one sample per step
`[gate]`; each starts with an imperative `[warn]`. A step that can fail says how to see that it worked.

**Tables.** For things with two or more attributes. A header row; a unique first column; no empty, merged, or multi-paragraph
cell; at most 5 columns `[gate]`. No paragraph repeats the table.
*Width:* columns do not wrap well. If two columns together hold more than about 75 characters in one row, the table gets a
scroll bar and hides the rest. Keep cells to a few words and inline code under 30 characters; aim for two or three columns.
Longer explanations belong in a `<deflist>`.

**Boxes.** `<warning>` for data loss, irreversible actions, and security. `<note>` for a condition that some readers need.
`<tip>` rarely. At most one per chapter and three per page, two sentences, 50 words, no block inside, never first on the page
or directly under a heading `[gate]`. A warning stands before the step it applies to. Most boxes are ordinary sentences.

**Links.** The text names the content: "which fixes run for in-between versions". Never "here" or "more". Each target once in the
body, one link per sentence, two per paragraph, 15 per page; none in headings `[gate]`. Table cells of reference pages do not
count. No link carries a step the reader needs. A page that uses library types links its entry points, at most five, to the API
documentation.

**Tooltips.** At the first use of a glossary term that the page does not explain itself. At most one per term, two in the lead.

**Diagrams.** Only if all three hold: it shows order, containment, or a decision; the reader must hold more than three parts at
once; the data before and after does not already show it. PlantUML only, at most 12 nodes, labels up to 4 words, no colors
`[gate]`. The text carries the same information. *Width:* a wide diagram shrinks to the column and becomes hard to read. A
left-to-right chain fits with about 60 characters of box and label text; use short names, or draw it from top to bottom.

**Images.** `alt` with 40 to 150 characters `[gate]`, and a second file `NAME_dark.svg`. Code and terminal output are text, not pictures.

---

## 11. Markup

### 11.1 The page

The topic `id` equals the file name. File names are unique over all folders. `[gate]`

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE topic SYSTEM "https://resources.jetbrains.com/writerside/1.0/xhtml-entities.dtd">
<topic xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
       xsi:noNamespaceSchemaLocation="https://resources.jetbrains.com/writerside/1.0/topic.v2.xsd"
       id="rename-a-field" title="Rename a field">
    <link-summary id="summary">One sentence, 70 to 160 characters, that says what the reader gets here.</link-summary>
    <web-summary rel="summary"/>

    <p>Lead.</p>

    <p>Old settings store the theme as <code>colorScheme</code>:</p>
    <compare type="top-bottom" first-title="Before" second-title="After">
        <code-block lang="json" src="samples/howto/rename-field-before.json"/>
        <code-block lang="json" src="samples/howto/rename-field-after.json"/>
    </compare>

    <chapter title="Write the fix" id="write-the-fix">
        <p>What the code does and where it goes.</p>
        <code-block lang="java" src="regions/howto-rename-field.java"/>
    </chapter>

    <seealso>
        <category ref="tasks">
            <a href="rename-many-fields.topic"/>
        </category>
    </seealso>
</topic>
```

The summary is one plain sentence without `&`, `<`, `>`, or variables, and no other page has it `[gate]`. It appears in search
results. Hubs take their `<web-summary>` the same way.

### 11.2 Elements

| Need | Element |
| --- | --- |
| Section of a page | `<chapter title="..." id="...">` |
| Code in a heading | `<chapter id="..."><title>Read <code>Schema</code></title>` |
| Steps | `<procedure title="..." id="..."><step><p>...</p></step>` |
| Terms | `<deflist type="medium"><def title="..." id="..."><p>...</p></def>`; code terms with a `<title>` child |
| Table | `<table><tr><td>...</td></tr>`; the first row is the header |
| List | `<list><li><p>...</p></li></list>`; `type="decimal"` for a sequence |
| Before and after | `<compare type="top-bottom" first-title="..." second-title="...">` |
| Alternatives | `<tabs group="build-tool">` with `<tab title="Maven" group-key="maven">`, then `Gradle`, `gradle` |
| Formats | `<tabs group="format">` with the keys `json`, `yaml`, `toml`, `xml` |
| Optional depth | `collapsible="true"` on a chapter or code block; never hide a step, a warning, or data loss |
| Link to a page | `<a href="which-fixes-run.topic">text</a>`: the bare file name, no folder, no `.html`; empty takes the page title |
| Link to a chapter | `<a href="which-fixes-run.topic" anchor="gaps">text</a>` |
| Link to a class | `<a href="%api%/de/splatgames/aether/datafixers/api/fix/DataFix.html"><code>DataFix</code></a>` |
| Glossary term | `<tooltip term="data version">data version</tooltip>`, spelled as in `docs/cfg/glossary.xml` |
| Files, buttons | `<path>pom.xml</path>`, `<control>Run</control>` |
| Boxes | `<note><p>...</p></note>`, `<tip>`, `<warning>` |
| Shared text | `<include from="lib.topic" element-id="add-dependencies"/>` |
| Closing links | `<seealso><category ref="next">`; categories `next`, `concepts`, `tasks`, `reference`, `api` |

Variables: `%product% %version% %group% %bom% %core% %codec% %testkit% %schema-tools% %cli% %spring-starter% %gson% %jackson%
%snakeyaml% %java% %maven% %api%`.

Tab groups are only `build-tool` and `format`, spelled as shown: the site remembers the choice across pages `[gate]`.

### 11.3 A hub

```xml
<section-starting-page>
    <title>Change your data</title>
    <description>One sentence.</description>
    <spotlight>
        <a href="rename-a-field.topic" type="start" summary="What the reader gets.">Rename a field</a>
        <a href="how-a-migration-runs.topic" type="learn" summary="What the reader gets."/>
    </spotlight>
    <primary>
        <title>Change fields</title>
        <a href="add-a-field.topic" summary="What the reader gets."/>
    </primary>
    <misc>
        <links narrow="true">
            <group><title>Formats</title><a href="..." summary="..."/><a href="..." summary="..."/></group>
        </links>
    </misc>
</section-starting-page>
```

Nothing else stands beside it except the summaries. Icons for `type`: `start learn tools data development documents idea install
integration key library search server settings check-list experiment`.

### 11.4 Traps of the builder

The builder says nothing about most of these; the page gate does.

| Mistake | What the reader gets |
| --- | --- |
| an element that does not exist: `<strong>`, `<ul>`, `<h2>`, `<quote>`, a typo | the element *and its text* are gone |
| an attribute that does not exist: `emphasize-lines`, `caption`, `title-before` | it is ignored |
| a chapter, procedure, or `def` without `id` | links to it break with the next build |
| an `id` inside a snippet of `lib.topic` | duplicate ids where it is included twice |
| `<` typed in text: `Dynamic<T>` | the text is gone; write `Dynamic&lt;T&gt;` |
| XML or generics in a typed code block without `<![CDATA[...]]>` | parts of the code are gone |
| a block inside a `<p>` | an error; blocks stand beside a `<p>` |
| malformed XML | "topic does not exist" at every link to the page |
| PlantUML other than activity or sequence without `!pragma layout smetana` | an error picture in the page |
| Mermaid, D2, `<math>` | nothing, or a build error |
| `<shortcut>`, an image without `_dark` pair | a build warning, which fails the site build |
| a comparison without exactly two code blocks | an error |

Not used: `<br>`, `<format>`, `<inline-frame>`, `<video>`, `<api-doc>`, `<tldr>`, remote images, `include-lines`,
`include-symbol`, Markdown topics.

### 11.5 Exceptions

A `[gate]` rule can be wrong for one block. Put the reason directly before the block. Markup, code source, and
planning rules cannot be suppressed.

```xml
<!-- gate: allow sentence-length - the sentence quotes the message as it is printed -->
```

---

## 12. Review

A page is done when the gate is clean and both reviews are closed.

1. **Gate.** No review before it is green.
2. **Truth review.** Reads the code first, then the page. Tries to break it: missing field, wrong type, data at a version in
   between, a second run. Questions 1 to 5.
3. **Reader review.** Gets the page and the reader's situation, not the writer's notes. Questions 6 to 19. Performs quickstart,
   tutorial, and how-to pages from an empty directory, typing only what the page says, and logs every guess.
4. **Findings only.** Location, quote, violated question, consequence for the reader, replacement text. No score, no praise. A
   request to *add* text names the reader's question that stays open.
5. **One fixer** decides each finding: fix, or decline with a reason. A truth finding is declined only with a run.
6. **Second review** only for a "no" on questions 1 to 5 or 7.
7. **Section pass.** One reader reads all pages of a section in order: contradictions, repeats, same openings, same outline.

Answer yes, no, or not applicable. A "no" needs a quote. **!** blocks the page.

| # | Question |
| --- | --- |
| 1 **!** | Is every sample from a compiled source, and is every output asserted? |
| 2 **!** | Can each statement about behavior be pointed to code, a test, or a run? |
| 3 **!** | Does every class, method, option, and exception exist in this release? |
| 4 **!** | Is data loss stated where it can happen? |
| 5 | Does it say what happens to a missing field, another type, a rule that does not match? |
| 6 | Can you write the reader's question in one sentence, and does the first screen answer it? |
| 7 | Can the reader finish with this page alone? |
| 8 | Does a task page end with a check on data? |
| 9 | Is exactly one way recommended? |
| 10 | Is each term introduced by a situation, before or with its name? |
| 11 | Do later ideas (section 3) stay off the page or get one plain sentence? |
| 12 | Are data before and after shown for the same record? |
| 13 | Is it clear where each fragment goes and what it assumes? |
| 14 | Would you accept the sample in production code? |
| 15 | Does each diagram meet the three conditions? |
| 16 | Does every paragraph pass the tests of section 6? |
| 17 | Is no part there only because the kind has one? |
| 18 | Do the headings alone tell what the page answers? |
| 19 | Is no fact explained at length on a second page? |

**Prediction test** for concept pages: the truth reviewer prepares three inputs, the reader reviewer predicts the results from the
page alone, then the inputs are run. A wrong prediction is a finding.

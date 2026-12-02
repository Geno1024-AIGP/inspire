package com.geno1024.aigp.inspire.core.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownInlineParserTest {

    @Test
    fun `plain text`() {
        assertEquals(listOf(InlineMarkdown.Text("hello world")), parseInlines("hello world"))
    }

    @Test
    fun `single backtick code`() {
        assertEquals(
            listOf(InlineMarkdown.Text("a "), InlineMarkdown.Code("code"), InlineMarkdown.Text(" b")),
            parseInlines("a `code` b"),
        )
    }

    @Test
    fun `triple backtick code`() {
        assertEquals(
            listOf(InlineMarkdown.Text("x "), InlineMarkdown.Code("c\nc"), InlineMarkdown.Text(" y")),
            parseInlines("x ```c\nc``` y"),
        )
    }

    @Test
    fun `bold italic strike and code`() {
        assertEquals(
            listOf(
                InlineMarkdown.Bold(listOf(InlineMarkdown.Text("b"))),
                InlineMarkdown.Text(" "),
                InlineMarkdown.Italic(listOf(InlineMarkdown.Text("i"))),
                InlineMarkdown.Text(" "),
                InlineMarkdown.Strikethrough(listOf(InlineMarkdown.Text("s"))),
                InlineMarkdown.Text(" "),
                InlineMarkdown.Code("c"),
            ),
            parseInlines("**b** *i* ~~s~~ `c`"),
        )
    }

    @Test
    fun `underscore bold and italic`() {
        assertEquals(
            listOf(
                InlineMarkdown.Bold(listOf(InlineMarkdown.Text("b"))),
                InlineMarkdown.Text(" "),
                InlineMarkdown.Italic(listOf(InlineMarkdown.Text("i"))),
            ),
            parseInlines("__b__ _i_"),
        )
    }

    @Test
    fun `link with inner markup`() {
        assertEquals(
            listOf(
                InlineMarkdown.Link(
                    listOf(
                        InlineMarkdown.Text("a "),
                        InlineMarkdown.Code("code"),
                        InlineMarkdown.Text(" b"),
                    ),
                    "https://x.com",
                ),
            ),
            parseInlines("[a `code` b](https://x.com)"),
        )
    }

    @Test
    fun `image renders alt text`() {
        assertEquals(
            listOf(InlineMarkdown.Text("!alt "), InlineMarkdown.Image("alt")),
            parseInlines("!alt ![alt](https://x.com/a.png)"),
        )
    }

    @Test
    fun `plain length counts visible text`() {
        val nodes = parseInlines("[**ab** `cd`](u) ef")
        assertEquals(8, nodes.sumOf { it.plainLength })
    }
}

class MarkdownBlockParserTest {

    @Test
    fun `headings and paragraph`() {
        val blocks = parseMarkdown("# Hi\n\nplain\n")
        assertEquals(4, blocks.size)
        assertTrue(blocks[0] is BlockMarkdown.Heading)
        assertEquals(1, (blocks[0] as BlockMarkdown.Heading).hLevel)
        assertTrue(blocks[1] is BlockMarkdown.Blank)
        assertEquals(BlockMarkdown.Paragraph(listOf(InlineMarkdown.Text("plain"))), blocks[2])
        assertTrue(blocks[3] is BlockMarkdown.Blank)
    }

    @Test
    fun `all heading levels`() {
        val text = (1..6).joinToString("\n") { "#".repeat(it) + " h$it" }
        val blocks = parseMarkdown(text)
        assertEquals((1..6).toList(), blocks.map { (it as BlockMarkdown.Heading).hLevel })
    }

    @Test
    fun `bullet ordered task quote`() {
        val blocks = parseMarkdown("- a\n1. b\n- [x] c\n- [ ] d\n> e")
        assertEquals(5, blocks.size)
        assertEquals(BlockMarkdown.Bullet(0, listOf(InlineMarkdown.Text("a"))), blocks[0])
        assertEquals(BlockMarkdown.Ordered(0, 1, listOf(InlineMarkdown.Text("b"))), blocks[1])
        assertEquals(BlockMarkdown.Task(true, 0, listOf(InlineMarkdown.Text("c"))), blocks[2])
        assertEquals(BlockMarkdown.Task(false, 0, listOf(InlineMarkdown.Text("d"))), blocks[3])
        assertEquals(BlockMarkdown.Quote(listOf(InlineMarkdown.Text("e"))), blocks[4])
    }

    @Test
    fun `indented list items keep a level`() {
        val blocks = parseMarkdown("- a\n  - b\n    * c")
        assertEquals(listOf(0, 1, 2), blocks.map { it.level })
    }

    @Test
    fun `ordered list keeps the source number`() {
        val blocks = parseMarkdown("3. three\n4. four")
        assertEquals(
            listOf(
                BlockMarkdown.Ordered(0, 3, listOf(InlineMarkdown.Text("three"))),
                BlockMarkdown.Ordered(0, 4, listOf(InlineMarkdown.Text("four"))),
            ),
            blocks,
        )
    }

    @Test
    fun `code fence keeps language and content`() {
        val blocks = parseMarkdown("```kotlin\nval x = 1\n```")
        assertEquals(
            listOf(BlockMarkdown.CodeFence("kotlin", "val x = 1")),
            blocks,
        )
    }

    @Test
    fun `mermaid fence falls back to plain code`() {
        val blocks = parseMarkdown("```mermaid\ngraph TD\n  A-->B\n```")
        assertEquals(
            listOf(BlockMarkdown.CodeFence("mermaid", "graph TD\n  A-->B")),
            blocks,
        )
    }

    @Test
    fun `unclosed code fence still emits the buffered code`() {
        val blocks = parseMarkdown("```sh\necho hi")
        assertEquals(listOf(BlockMarkdown.CodeFence("sh", "echo hi")), blocks)
    }

    @Test
    fun `table headers and rows`() {
        val text = "| a | b |\n|---|---|\n| 1 | 2 |"
        val blocks = parseMarkdown(text)
        assertTrue(blocks.size == 1 && blocks[0] is BlockMarkdown.Table)
        val table = blocks[0] as BlockMarkdown.Table
        assertEquals(2, table.headers.size)
        assertEquals(1, table.rows.size)
        assertEquals(InlineMarkdown.Text("a"), table.headers[0].single())
        assertEquals(InlineMarkdown.Text("2"), table.rows[0][1].single())
    }

    @Test
    fun `hr and blank`() {
        val blocks = parseMarkdown("---\n\n")
        assertTrue(blocks[0] is BlockMarkdown.Hr)
        assertTrue(blocks[1] is BlockMarkdown.Blank)
    }

    @Test
    fun `empty input produces no blocks`() {
        assertEquals(emptyList<BlockMarkdown>(), parseMarkdown(""))
    }
}

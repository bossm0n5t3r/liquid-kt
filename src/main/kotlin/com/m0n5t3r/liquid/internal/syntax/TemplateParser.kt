package com.m0n5t3r.liquid.internal.syntax

import com.m0n5t3r.liquid.LiquidParseException
import com.m0n5t3r.liquid.internal.runtime.RUBY_ASCII_WHITESPACE
import com.m0n5t3r.liquid.internal.runtime.RUBY_STRIP_WHITESPACE

// Liquid::Assign::Syntax: `(VariableSignature+)\s*=\s*(.*)`, matched anywhere in the markup.
private val ASSIGN_SYNTAX =
    Regex("""((?:\(?[\w\-.\[\]]\)?)+)\s*=\s*(.*)""", RegexOption.DOT_MATCHES_ALL)
private val IF_BRANCH_TERMINATORS = setOf("else", "elsif", "endif")
private val IF_END_TERMINATORS = setOf("endif")
private val UNLESS_BRANCH_TERMINATORS = setOf("else", "elsif", "endunless")
private val UNLESS_END_TERMINATORS = setOf("endunless")
private val FOR_BRANCH_TERMINATORS = setOf("else", "endfor")
private val FOR_END_TERMINATORS = setOf("endfor")
private val IFCHANGED_END_TERMINATORS = setOf("endifchanged")
private val CAPTURE_END_TERMINATORS = setOf("endcapture")
private val TABLEROW_END_TERMINATORS = setOf("endtablerow")
private val TABLEROW_ATTRIBUTES = setOf("cols", "limit", "offset", "range")
private val CASE_BRANCH_TERMINATORS = setOf("when", "else", "endcase")

internal fun parseTemplate(segments: List<Segment>): RootNode {
    val parser = TemplateParser(segments)
    return parser.parse()
}

// Liquid::InlineComment rejects a line that starts with anything but `#`.
private val INLINE_COMMENT_INVALID = Regex("\\n[$RUBY_ASCII_WHITESPACE]*[^#$RUBY_ASCII_WHITESPACE]")

private class TemplateParser(
    private val segments: List<Segment>,
    private val inLiquidTag: Boolean = false,
) {
    private var position = 0

    fun parse(): RootNode {
        val children = parseBlock(emptySet())
        if (position < segments.size) {
            val segment = segments[position]
            if (segment is TagSegment) {
                throw LiquidParseException("Unexpected '${segment.name}'", segment.line)
            }
            throw LiquidParseException("Unexpected segment", segment.line)
        }
        return RootNode(children)
    }

    private fun parseBlock(terminators: Set<String>): List<Node> {
        val children = mutableListOf<Node>()
        while (position < segments.size) {
            when (val segment = segments[position]) {
                is TextSegment -> {
                    children.add(TextNode(segment.text, segment.verbatim))
                    position++
                }
                is OutputSegment -> {
                    children.add(parseOutput(segment.expression, segment.line))
                    position++
                }
                is SilentSegment -> {
                    children.add(SilentNode)
                    position++
                }
                // Each liquid tag is parsed on its own, so its blocks cannot span its end.
                is LiquidTagSegment -> {
                    children.addAll(
                        TemplateParser(segment.segments, inLiquidTag = true).parse().children
                    )
                    position++
                }
                is TagSegment -> {
                    if (segment.name in terminators) {
                        return children
                    }
                    when (segment.name) {
                        "if" -> children.add(stripBlankIf(parseIf()))
                        "unless" ->
                            children.add(stripBlankIf(parseIf("endunless", negateFirst = true)))
                        "for" -> children.add(parseTagHeader(segment) { parseFor() })
                        "tablerow" -> children.add(parseTagHeader(segment) { parseTableRow() })
                        "assign" -> children.add(parseTagHeader(segment) { parseAssign() })
                        "capture" -> children.add(parseTagHeader(segment) { parseCapture() })
                        "case" -> children.add(parseCase())
                        "cycle" -> children.add(parseTagHeader(segment) { parseCycle() })
                        "ifchanged" -> children.add(parseIfChanged())
                        "include",
                        "render" -> children.add(parseTagHeader(segment) { parsePartial() })
                        "increment",
                        "decrement" -> children.add(parseTagHeader(segment) { parseCounter() })
                        // `{% echo x %}` is the tag form of `{{ x }}`.
                        "echo" -> {
                            val displayMarkup =
                                segment.rawMarkup.trimStart { it in RUBY_ASCII_WHITESPACE }
                            children.add(parseOutput(segment.markup, segment.line, displayMarkup))
                            position++
                        }
                        "#" -> {
                            checkInlineComment(segment)
                            children.add(SilentNode)
                            position++
                        }
                        "break",
                        "continue" -> {
                            children.add(
                                if (segment.name == "break") InterruptNode.BREAK
                                else InterruptNode.CONTINUE
                            )
                            position++
                        }
                        else -> throw unknownTag(segment, topLevel = terminators.isEmpty())
                    }
                }
            }
        }
        return children
    }

    // Liquid explains a stray `else` or end tag at the top of a liquid tag.
    private fun unknownTag(tag: TagSegment, topLevel: Boolean): LiquidParseException {
        val message =
            when {
                !inLiquidTag || !topLevel -> "Unknown tag '${tag.name}'"
                tag.name == "else" -> "liquid tag does not expect 'else' tag"
                tag.name.startsWith("end") ->
                    "'${tag.name}' is not a valid delimiter for liquid tags. use %}"
                else -> "Unknown tag '${tag.name}'"
            }
        return LiquidParseException(message, tag.line)
    }

    // Like Liquid, an output with no markup (`{{}}`, `{{ }}`, `{% echo %}`) renders nothing, but
    // it is still output, so it stays as an empty verbatim text that keeps its block non-blank.
    private fun parseOutput(markup: String, line: Int, displayMarkup: String = markup): Node =
        if (markup.all { it in RUBY_ASCII_WHITESPACE }) TextNode("", verbatim = true)
        else {
            val expression =
                try {
                    parseExpression(markup, line)
                } catch (error: LiquidParseException) {
                    error.markupContext =
                        LiquidParseException.MarkupContext("{{$displayMarkup}}", line)
                    throw error
                }
            OutputNode(expression, line)
        }

    private fun checkInlineComment(tag: TagSegment) {
        val markup = tag.markup.trimStart { it in RUBY_ASCII_WHITESPACE }
        if (INLINE_COMMENT_INVALID.containsMatchIn(markup)) {
            throw LiquidParseException(
                "Syntax error in tag '#' - Each line of comments must be prefixed by the '#' character",
                tag.line,
            )
        }
    }

    private fun parseIf(
        endName: String = "endif",
        negateFirst: Boolean = false,
        ifLine: Int? = null,
    ): IfNode {
        val ifTag = segments[position] as TagSegment
        val markupLine = ifLine ?: ifTag.line
        val condition =
            parseTagHeader(ifTag, markupLine) {
                if (ifTag.markup.isBlank()) {
                    throw LiquidParseException(
                        "[:end_of_string] is not a valid expression",
                        ifTag.line,
                    )
                }
                parseCondition(ifTag.markup, ifTag.line)
            }
        position++
        val unless = endName == "endunless"
        val thenChildren =
            parseBlock(if (unless) UNLESS_BRANCH_TERMINATORS else IF_BRANCH_TERMINATORS)
        if (position >= segments.size) {
            throw neverClosed(ifTag)
        }
        val endTag = segments[position] as TagSegment
        val elseChildren =
            when (endTag.name) {
                "elsif" -> listOf(parseIf(endName, ifLine = markupLine).copy(elsif = true))
                "else" -> {
                    position++
                    val block =
                        parseBlock(if (unless) UNLESS_END_TERMINATORS else IF_END_TERMINATORS)
                    if (position >= segments.size) {
                        throw neverClosed(ifTag)
                    }
                    expectTerminator(endName)
                    block
                }
                endName -> {
                    position++
                    emptyList()
                }
                else -> throw LiquidParseException("Unexpected '${endTag.name}'", endTag.line)
            }
        // Lower unless to the existing conditional AST; only its first condition is negated.
        return IfNode(
            condition,
            if (negateFirst) elseChildren else thenChildren,
            if (negateFirst) thenChildren else elseChildren,
            ifTag.line,
        )
    }

    // Mirrors Liquid::TableRow#strict2_parse: `item in collection` and `name: value` attributes.
    private fun parseTableRow(): TableRowNode {
        val tag = segments[position] as TagSegment
        val rest = tag.markup
        val parser = ExpressionParser(tokenizeExpression(rest, tag.line))
        val variable = parser.consumeIdentifier()
        if (!parser.matchIdentifier("in")) {
            throw LiquidParseException("For loops require an 'in' clause", tag.line)
        }
        val collection = parser.parseOperand()
        parser.match(TComma::class)
        val attributes = mutableMapOf<String, ExpressionNode>()
        while (parser.atIdentifier()) {
            val attribute = parser.consumeIdentifier()
            if (attribute !in TABLEROW_ATTRIBUTES) {
                throw LiquidParseException(
                    "Invalid attribute '$attribute' in tablerow loop. " +
                        "Valid attributes are cols, limit, offset, and range",
                    tag.line,
                )
            }
            parser.expect(TColon(0))
            attributes[attribute] = parser.parseOperand()
            parser.match(TComma::class)
        }
        parser.expect(TEof(0))
        position++
        val children = parseBlock(TABLEROW_END_TERMINATORS)
        if (position >= segments.size) {
            throw neverClosed(tag)
        }
        expectTerminator("endtablerow")
        // Liquid accepts `range` but does not use it when rendering.
        return TableRowNode(
            variable,
            collection,
            attributes["cols"],
            attributes["limit"],
            attributes["offset"],
            children,
            tag.line,
        )
    }

    // Mirrors Liquid::Include#strict2_parse and Liquid::Render#strict2_parse.
    private fun parsePartial(): Node {
        val tag = segments[position] as TagSegment
        val parser = ExpressionParser(tokenizeExpression(tag.markup, tag.line))
        val isRender = tag.name == "render"
        val name = if (isRender) (parser.expect(TString("", 0)) as TString).value else null
        val nameExpression =
            if (name == null) parser.parseValueExpression() else StringLiteral(name)
        val isFor = parser.matchIdentifier("for")
        val variable =
            if (isFor || parser.matchIdentifier("with")) parser.parseValueExpression() else null
        val alias = if (parser.matchIdentifier("as")) parser.consumeIdentifier() else null
        parser.match(TComma::class)
        val attributes = mutableListOf<Pair<String, ExpressionNode>>()
        while (parser.atIdentifier()) {
            val key = parser.consumeIdentifier()
            parser.expect(TColon(0))
            attributes.add(key to parser.parseValueExpression())
            parser.match(TComma::class)
        }
        parser.expect(TEof(0))
        position++
        return if (name != null) RenderNode(name, variable, isFor, alias, attributes, tag.line)
        else IncludeNode(nameExpression, variable, alias, attributes, tag.line)
    }

    private fun parseFor(): ForNode {
        val forTag = segments[position] as TagSegment
        val rest = forTag.markup.trimStart { it in RUBY_ASCII_WHITESPACE }
        if (rest.isEmpty()) {
            throw LiquidParseException("Expected id but found end_of_string", forTag.line)
        }
        val lexemes = mutableListOf<String>()
        val tokens = tokenizeExpression(rest, forTag.line, lexemes)
        val parser = ExpressionParser(tokens)
        val variable = parser.consumeIdentifier()
        if (!parser.matchIdentifier("in")) {
            throw LiquidParseException("For loops require an 'in' clause", forTag.line)
        }
        val collectionStart = parser.position
        val collection = parser.parseOperand()
        val continuationKey =
            variable + "-" + lexemes.subList(collectionStart, parser.position).joinToString("")
        val reversed = parser.matchIdentifier("reversed")
        var limit: ExpressionNode? = null
        var offset: ExpressionNode? = null
        var offsetContinue = false
        // Mirrors Liquid::For#strict_parse: attributes follow while a comma or an id does.
        while (parser.atComma() || parser.atIdentifier()) {
            parser.match(TComma::class)
            val attribute =
                if (parser.matchIdentifier("limit")) "limit"
                else if (parser.matchIdentifier("offset")) "offset"
                else
                    throw LiquidParseException(
                        "Invalid attribute in for loop. Valid attributes are limit and offset",
                        forTag.line,
                    )
            parser.expect(TColon(0))
            val expression = parser.parseOperand()
            if (attribute == "limit") limit = expression
            else {
                offsetContinue =
                    expression is Variable &&
                        expression.name == "continue" &&
                        expression.path.isEmpty()
                offset = if (offsetContinue) null else expression
            }
        }
        parser.expect(TEof(0))
        position++
        val children = parseBlock(FOR_BRANCH_TERMINATORS)
        if (position >= segments.size) {
            throw neverClosed(forTag)
        }
        val elseChildren =
            when ((segments[position] as TagSegment).name) {
                "else" -> {
                    position++
                    val block = parseBlock(FOR_END_TERMINATORS)
                    if (position >= segments.size) {
                        throw neverClosed(forTag)
                    }
                    expectTerminator("endfor")
                    block
                }
                "endfor" -> {
                    position++
                    emptyList()
                }
                else -> throw LiquidParseException("Expected 'endfor'", forTag.line)
            }
        // Liquid::For drops the whitespace-only text of both bodies when they are blank.
        val blank = isBlank(children) && isBlank(elseChildren)
        return ForNode(
            variable,
            collection,
            continuationKey,
            limit,
            offset,
            offsetContinue,
            reversed,
            if (blank) stripBlank(children) else children,
            if (blank) stripBlank(elseChildren) else elseChildren,
            forTag.line,
        )
    }

    // Mirrors Liquid::Assign#strict2_parse: an unanchored regex splits the markup at `=`, then the
    // left side must be one id and the right side is an output expression.
    private fun parseAssign(): AssignNode {
        val assignTag = segments[position] as TagSegment
        val markup = assignTag.markup
        val match =
            ASSIGN_SYNTAX.find(markup)
                ?: throw LiquidParseException(
                    "Syntax Error in 'assign' - Valid syntax: assign [var] = [source]",
                    assignTag.line,
                )
        // Each side keeps the physical line it starts on.
        fun lineAt(index: Int) = assignTag.line + markup.substring(0, index).count { it == '\n' }
        val targetGroup = checkNotNull(match.groups[1])
        val sourceGroup = checkNotNull(match.groups[2])
        val target =
            ExpressionParser(
                tokenizeExpression(
                    targetGroup.value,
                    lineAt(targetGroup.range.first),
                    keywordsAsIdentifiers = true,
                )
            )
        val name = target.consumeIdentifier()
        target.expect(TEof(0))
        val parser =
            ExpressionParser(tokenizeExpression(sourceGroup.value, lineAt(sourceGroup.range.first)))
        val expression = parser.parseAssignExpression()
        parser.expect(TEof(0))
        position++
        return AssignNode(name, expression, assignTag.line)
    }

    private fun parseCapture(): CaptureNode {
        val captureTag = segments[position] as TagSegment
        val tokens =
            tokenizeExpression(
                captureTag.markup,
                captureTag.line,
                keywordsAsIdentifiers = true,
            )
        val parser = ExpressionParser(tokens)
        val name = parser.consumeIdentifier()
        parser.expect(TEof(0))
        position++
        val children = parseBlock(CAPTURE_END_TERMINATORS)
        if (position >= segments.size) {
            throw neverClosed(captureTag)
        }
        expectTerminator("endcapture")
        return CaptureNode(name, children, captureTag.line)
    }

    // Liquid::Ifchanged is a plain block: its markup is ignored.
    private fun parseIfChanged(): IfChangedNode {
        val tag = segments[position++] as TagSegment
        val children = parseBlock(IFCHANGED_END_TERMINATORS)
        if (position >= segments.size) throw neverClosed(tag)
        expectTerminator("endifchanged")
        return IfChangedNode(children, tag.line)
    }

    private fun parseCounter(): CounterNode {
        val tag = segments[position] as TagSegment
        val rest = tag.markup
        val parser =
            ExpressionParser(tokenizeExpression(rest, tag.line, keywordsAsIdentifiers = true))
        val name = parser.consumeIdentifier()
        parser.expect(TEof(0))
        position++
        return CounterNode(name, tag.name == "decrement", tag.line)
    }

    private fun parseCycle(): CycleNode {
        val tag = segments[position] as TagSegment
        val rest = tag.markup
        val lexemes = mutableListOf<String>()
        val parser = ExpressionParser(tokenizeExpression(rest, tag.line, lexemes))
        if (rest.isBlank()) {
            throw LiquidParseException(
                "Syntax Error in 'cycle' - Valid syntax: cycle [name :] var [, var2, var3 ...]",
                tag.line,
            )
        }
        val first = parser.parseValueExpression()
        val firstEnd = parser.position
        val group = if (parser.match(TColon::class)) first else null
        val values = mutableListOf<ExpressionNode>()
        val dynamicRanges = mutableMapOf<Int, String>()
        fun addValue(value: ExpressionNode, start: Int, end: Int) {
            if (value is RangeExpression && (value.start is Variable || value.end is Variable)) {
                dynamicRanges[values.size] = lexemes.subList(start, end).joinToString("")
            }
            values.add(value)
        }
        if (group == null) addValue(first, 0, firstEnd)
        else {
            val start = parser.position
            addValue(parser.parseValueExpression(), start, parser.position)
        }
        while (parser.match(TComma::class)) {
            if (parser.match(TEof::class)) {
                position++
                return CycleNode(group, values, tag.line, dynamicRanges)
            }
            val start = parser.position
            addValue(parser.parseValueExpression(), start, parser.position)
        }
        parser.expect(TEof(0))
        position++
        return CycleNode(group, values, tag.line, dynamicRanges)
    }

    private fun parseCase(): CaseNode {
        val caseTag = segments[position] as TagSegment
        val expression =
            parseTagHeader(caseTag) {
                val parser = caseExpressionParser(caseTag)
                val subject = parser.parseValueExpression()
                parser.expect(TEof(0))
                subject
            }
        position++
        // Liquid parses the prelude but never renders it.
        val blankPrelude = isBlank(parseBlock(CASE_BRANCH_TERMINATORS))
        val branches = mutableListOf<CaseBranch>()
        while (position < segments.size) {
            val tag = segments[position++] as TagSegment
            if (tag.name == "endcase") {
                val node = CaseNode(expression, branches, caseTag.line, blankPrelude)
                return if (!isBlank(node)) node
                else
                    node.copy(
                        branches = branches.map { it.copy(children = stripBlank(it.children)) }
                    )
            }
            val parser = caseExpressionParser(tag)
            val candidates = mutableListOf<ExpressionNode>()
            if (tag.name == "when") {
                do {
                    candidates.add(parser.parseValueExpression(comparisonLiterals = true))
                } while (parser.match(TComma::class) || parser.matchIdentifier("or"))
            }
            parser.expect(TEof(0))
            branches.add(CaseBranch(candidates, parseBlock(CASE_BRANCH_TERMINATORS), tag.line))
        }
        throw neverClosed(caseTag)
    }

    private fun caseExpressionParser(tag: TagSegment): ExpressionParser {
        val rest = tag.markup
        return ExpressionParser(tokenizeExpression(rest, tag.line))
    }

    private inline fun <T> parseTagHeader(
        tag: TagSegment,
        line: Int = tag.line,
        parse: () -> T,
    ): T {
        val headerPosition = position
        try {
            return parse()
        } catch (error: LiquidParseException) {
            // Once the parser advances past the header, errors belong to the block body.
            if (position == headerPosition) {
                val markup = tag.markup.trim { it in RUBY_STRIP_WHITESPACE }
                error.markupContext = LiquidParseException.MarkupContext(markup, line)
            }
            throw error
        }
    }

    // Liquid::If drops the whitespace-only text of every branch when all of them are blank.
    private fun stripBlankIf(node: IfNode): IfNode = if (isBlank(node)) stripIf(node) else node

    private fun stripIf(node: IfNode): IfNode =
        node.copy(
            children = stripBlank(node.children).map { if (it is IfNode) stripIf(it) else it },
            elseChildren =
                stripBlank(node.elseChildren).map { if (it is IfNode) stripIf(it) else it },
        )

    private fun neverClosed(tag: TagSegment): LiquidParseException =
        LiquidParseException("'${tag.name}' tag was never closed", tag.line)

    private fun expectTerminator(name: String) {
        if (position >= segments.size) {
            throw LiquidParseException("Expected '$name'", segments.lastOrNull()?.line ?: 1)
        }
        val tag = segments[position] as TagSegment
        if (tag.name != name) {
            throw LiquidParseException("Expected '$name' but found '${tag.name}'", tag.line)
        }
        position++
    }
}

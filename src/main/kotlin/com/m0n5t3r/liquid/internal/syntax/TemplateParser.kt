package com.m0n5t3r.liquid.internal.syntax

import com.m0n5t3r.liquid.LiquidParseException

private val IF_BRANCH_TERMINATORS = setOf("else", "elsif", "endif")
private val IF_END_TERMINATORS = setOf("endif")
private val UNLESS_BRANCH_TERMINATORS = setOf("else", "elsif", "endunless")
private val UNLESS_END_TERMINATORS = setOf("endunless")
private val FOR_BRANCH_TERMINATORS = setOf("else", "endfor")
private val FOR_END_TERMINATORS = setOf("endfor")
private val CAPTURE_END_TERMINATORS = setOf("endcapture")
private val CASE_BRANCH_TERMINATORS = setOf("when", "else", "endcase")

internal fun parseTemplate(segments: List<Segment>): RootNode {
    val parser = TemplateParser(segments)
    return parser.parse()
}

private class TemplateParser(private val segments: List<Segment>) {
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
                    children.add(TextNode(segment.text))
                    position++
                }
                is OutputSegment -> {
                    children.add(
                        OutputNode(parseExpression(segment.expression, segment.line), segment.line)
                    )
                    position++
                }
                is TagSegment -> {
                    if (segment.name in terminators) {
                        return children
                    }
                    when (segment.name) {
                        "if" -> children.add(parseIf())
                        "unless" -> children.add(parseIf("endunless", negateFirst = true))
                        "for" -> children.add(parseFor())
                        "assign" -> children.add(parseAssign())
                        "capture" -> children.add(parseCapture())
                        "case" -> children.add(parseCase())
                        "cycle" -> children.add(parseCycle())
                        "increment",
                        "decrement" -> children.add(parseCounter())
                        "break",
                        "continue" -> {
                            children.add(
                                if (segment.name == "break") InterruptNode.BREAK
                                else InterruptNode.CONTINUE
                            )
                            position++
                        }
                        else ->
                            throw LiquidParseException(
                                "Unknown tag '${segment.name}'",
                                segment.line,
                            )
                    }
                }
            }
        }
        return children
    }

    private fun parseIf(endName: String = "endif", negateFirst: Boolean = false): IfNode {
        val ifTag = segments[position] as TagSegment
        val condition = parseTagExpression(ifTag)
        position++
        val unless = endName == "endunless"
        val thenChildren =
            parseBlock(if (unless) UNLESS_BRANCH_TERMINATORS else IF_BRANCH_TERMINATORS)
        if (position >= segments.size) {
            throw LiquidParseException("Unclosed '${ifTag.name}'", ifTag.line)
        }
        val endTag = segments[position] as TagSegment
        val elseChildren =
            when (endTag.name) {
                "elsif" -> listOf(parseIf(endName))
                "else" -> {
                    position++
                    val block =
                        parseBlock(if (unless) UNLESS_END_TERMINATORS else IF_END_TERMINATORS)
                    if (position >= segments.size) {
                        throw LiquidParseException("Unclosed '${ifTag.name}'", ifTag.line)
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

    private fun parseFor(): ForNode {
        val forTag = segments[position] as TagSegment
        val content = forTag.content
        val nameEnd = content.indexOfFirst { it.isWhitespace() }
        if (nameEnd < 0) {
            throw LiquidParseException("Expected variable in 'for' tag", forTag.line)
        }
        val rest = content.substring(nameEnd + 1).trimStart()
        if (rest.isEmpty()) {
            throw LiquidParseException("Expected variable in 'for' tag", forTag.line)
        }
        val lexemes = mutableListOf<String>()
        val tokens = tokenizeExpression(rest, forTag.line, lexemes)
        val parser = ExpressionParser(tokens)
        val variable = parser.consumeIdentifier()
        if (!parser.matchIdentifier("in")) {
            throw LiquidParseException("Expected 'in' in 'for' tag", forTag.line)
        }
        val collectionStart = parser.position
        val collection = parser.parseExpression()
        val continuationKey =
            variable + "-" + lexemes.subList(collectionStart, parser.position).joinToString("")
        val reversed = parser.matchIdentifier("reversed")
        var limit: ExpressionNode? = null
        var offset: ExpressionNode? = null
        var offsetContinue = false
        while (!parser.match(TEof::class)) {
            parser.match(TComma::class)
            val attribute = parser.consumeIdentifier()
            if (attribute != "limit" && attribute != "offset") {
                throw LiquidParseException("Invalid 'for' attribute '$attribute'", forTag.line)
            }
            parser.expect(TColon(0))
            val expression = parser.parseExpression()
            if (attribute == "limit") limit = expression
            else {
                offsetContinue =
                    expression is Variable &&
                        expression.name == "continue" &&
                        expression.path.isEmpty()
                offset = if (offsetContinue) null else expression
            }
        }
        position++
        val children = parseBlock(FOR_BRANCH_TERMINATORS)
        if (position >= segments.size) {
            throw LiquidParseException("Unclosed 'for'", forTag.line)
        }
        val elseChildren =
            when ((segments[position] as TagSegment).name) {
                "else" -> {
                    position++
                    val block = parseBlock(FOR_END_TERMINATORS)
                    if (position >= segments.size) {
                        throw LiquidParseException("Unclosed 'for'", forTag.line)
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
        return ForNode(
            variable,
            collection,
            continuationKey,
            limit,
            offset,
            offsetContinue,
            reversed,
            children,
            elseChildren,
            forTag.line,
        )
    }

    private fun parseAssign(): AssignNode {
        val assignTag = segments[position++] as TagSegment
        val content = assignTag.content
        val nameEnd = content.indexOfFirst { it.isWhitespace() }
        if (nameEnd < 0) {
            throw LiquidParseException("Expected variable in 'assign' tag", assignTag.line)
        }
        val rest = content.substring(nameEnd)
        if (rest.isBlank()) {
            throw LiquidParseException("Expected variable in 'assign' tag", assignTag.line)
        }
        val tokens = tokenizeExpression(rest, assignTag.line)
        val parser = ExpressionParser(tokens)

        val name = parser.consumeIdentifier()
        parser.expect(TAssign(0))
        val expression = parser.parseAssignExpression()
        parser.expect(TEof(0))

        return AssignNode(name, expression, assignTag.line)
    }

    private fun parseCapture(): CaptureNode {
        val captureTag = segments[position++] as TagSegment
        val content = captureTag.content
        val nameEnd = content.indexOfFirst { it.isWhitespace() }
        if (nameEnd < 0) {
            throw LiquidParseException("Expected variable in 'capture' tag", captureTag.line)
        }
        val tokens =
            tokenizeExpression(
                content.substring(nameEnd),
                captureTag.line,
                keywordsAsIdentifiers = true,
            )
        val parser = ExpressionParser(tokens)
        val name = parser.consumeIdentifier()
        parser.expect(TEof(0))
        val children = parseBlock(CAPTURE_END_TERMINATORS)
        if (position >= segments.size) {
            throw LiquidParseException("Unclosed 'capture'", captureTag.line)
        }
        expectTerminator("endcapture")
        return CaptureNode(name, children, captureTag.line)
    }

    private fun parseCounter(): CounterNode {
        val tag = segments[position++] as TagSegment
        val nameEnd = tag.content.indexOfFirst { it.isWhitespace() }
        val rest = if (nameEnd < 0) "" else tag.content.substring(nameEnd)
        val parser =
            ExpressionParser(tokenizeExpression(rest, tag.line, keywordsAsIdentifiers = true))
        val name = parser.consumeIdentifier()
        parser.expect(TEof(0))
        return CounterNode(name, tag.name == "decrement", tag.line)
    }

    private fun parseCycle(): CycleNode {
        val tag = segments[position++] as TagSegment
        val nameEnd = tag.content.indexOfFirst { it.isWhitespace() }
        val rest = if (nameEnd < 0) "" else tag.content.substring(nameEnd)
        val lexemes = mutableListOf<String>()
        val parser = ExpressionParser(tokenizeExpression(rest, tag.line, lexemes))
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
            if (parser.match(TEof::class)) return CycleNode(group, values, tag.line, dynamicRanges)
            val start = parser.position
            addValue(parser.parseValueExpression(), start, parser.position)
        }
        parser.expect(TEof(0))
        return CycleNode(group, values, tag.line, dynamicRanges)
    }

    private fun parseCase(): CaseNode {
        val caseTag = segments[position++] as TagSegment
        val subjectParser = caseExpressionParser(caseTag)
        val expression = subjectParser.parseValueExpression()
        subjectParser.expect(TEof(0))
        // Liquid parses the prelude but never renders it.
        parseBlock(CASE_BRANCH_TERMINATORS)
        val branches = mutableListOf<CaseBranch>()
        while (position < segments.size) {
            val tag = segments[position++] as TagSegment
            if (tag.name == "endcase") {
                return CaseNode(expression, branches, caseTag.line)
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
        throw LiquidParseException("Unclosed 'case'", caseTag.line)
    }

    private fun caseExpressionParser(tag: TagSegment): ExpressionParser {
        val nameEnd = tag.content.indexOfFirst { it.isWhitespace() }
        val rest = if (nameEnd < 0) "" else tag.content.substring(nameEnd)
        return ExpressionParser(tokenizeExpression(rest, tag.line))
    }

    private fun parseTagExpression(tag: TagSegment): ExpressionNode {
        val content = tag.content
        val nameEnd = content.indexOfFirst { it.isWhitespace() }
        if (nameEnd < 0) {
            throw LiquidParseException("Expected expression in '${tag.name}' tag", tag.line)
        }
        val rest = content.substring(nameEnd)
        if (rest.isEmpty()) {
            throw LiquidParseException("Expected expression in '${tag.name}' tag", tag.line)
        }
        return parseExpression(rest, tag.line)
    }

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

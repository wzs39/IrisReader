(function () {
    "use strict";

    function escapeHtml(text) {
        return String(text || "")
            .replace(/&/g, "&amp;")
            .replace(/</g, "&lt;")
            .replace(/>/g, "&gt;")
            .replace(/"/g, "&quot;")
            .replace(/'/g, "&#39;");
    }

    var LANG_KEYWORDS = {
        kotlin: /\b(package|import|fun|val|var|class|object|interface|enum|sealed|data|suspend|return|if|else|when|for|while|do|try|catch|finally|throw|override|private|internal|public|protected|abstract|open|companion|by|in|is|as|null|true|false|this|super)\b/,
        java: /\b(package|import|class|interface|enum|extends|implements|return|if|else|switch|case|default|for|while|do|try|catch|finally|throw|new|public|private|protected|static|final|void|null|true|false|this|super)\b/,
        python: /\b(def|class|import|from|as|return|if|elif|else|for|while|try|except|finally|raise|with|lambda|yield|pass|break|continue|and|or|not|in|is|None|True|False|async|await)\b/,
        js: /\b(const|let|var|function|return|if|else|switch|case|for|while|do|try|catch|finally|throw|new|class|extends|import|export|default|async|await|null|undefined|true|false|this|typeof|instanceof)\b/,
        c: /\b(include|define|struct|typedef|enum|union|return|if|else|switch|case|default|for|while|do|break|continue|const|static|extern|void|int|long|float|double|char|bool|true|false|NULL|nullptr|class|template|auto)\b/,
        sql: /\b(SELECT|FROM|WHERE|JOIN|LEFT|RIGHT|INNER|OUTER|ON|GROUP|BY|ORDER|ASC|DESC|LIMIT|INSERT|INTO|VALUES|UPDATE|SET|DELETE|CREATE|TABLE|INDEX|DROP|ALTER|AND|OR|NOT|NULL|AS|DISTINCT|COUNT|SUM|AVG|MAX|MIN)\b/i
    };

    function resolveLangGroup(className) {
        var m = (className || "").toLowerCase().match(/language-([a-z0-9_+#-]+)/);
        if (!m) return null;
        var lang = m[1];
        if (lang === "kotlin" || lang === "kt" || lang === "kts") return "kotlin";
        if (lang === "java") return "java";
        if (lang === "python" || lang === "py") return "python";
        if (lang === "js" || lang === "ts" || lang === "javascript" || lang === "typescript" || lang === "jsx" || lang === "tsx") return "js";
        if (lang === "c" || lang === "cpp" || lang === "cc" || lang === "h" || lang === "hpp") return "c";
        if (lang === "sql") return "sql";
        if (lang === "json") return "json";
        if (lang === "bash" || lang === "sh" || lang === "shell") return "python";
        return null;
    }

    function highlightCodeBlock(codeEl) {
        var group = resolveLangGroup(codeEl.className);
        if (!group) return;
        var raw = codeEl.textContent || "";
        var lines = raw.split("\n");
        var kw = LANG_KEYWORDS[group];

        var rendered = lines.map(function (line) {
            if (group === "python" && /^\s*#/.test(line)) {
                return '<span class="tok-cmt">' + escapeHtml(line) + "</span>";
            }
            if ((group === "kotlin" || group === "java" || group === "js" || group === "c") && /^\s*\/\//.test(line)) {
                return '<span class="tok-cmt">' + escapeHtml(line) + "</span>";
            }
            if (group === "sql" && /^\s*--/.test(line)) {
                return '<span class="tok-cmt">' + escapeHtml(line) + "</span>";
            }

            var tokenRegex = /("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\/\/.*$|\b\d+(?:\.\d+)?\b|\b[A-Za-z_][A-Za-z0-9_]*\b)/g;
            var out = "";
            var last = 0;
            var match;
            while ((match = tokenRegex.exec(line)) !== null) {
                out += escapeHtml(line.slice(last, match.index));
                var tok = match[0];
                if (tok.indexOf("//") === 0 && (group === "kotlin" || group === "java" || group === "js" || group === "c")) {
                    out += '<span class="tok-cmt">' + escapeHtml(tok) + "</span>";
                } else if (tok.charAt(0) === '"' || tok.charAt(0) === "'") {
                    out += '<span class="tok-str">' + escapeHtml(tok) + "</span>";
                } else if (/^\d/.test(tok)) {
                    out += '<span class="tok-num">' + escapeHtml(tok) + "</span>";
                } else if (kw && kw.test(tok)) {
                    out += '<span class="tok-kw">' + escapeHtml(tok) + "</span>";
                } else if (group !== "json" && /^[A-Z][A-Za-z0-9_]*$/.test(tok)) {
                    out += '<span class="tok-type">' + escapeHtml(tok) + "</span>";
                } else {
                    out += escapeHtml(tok);
                }
                last = match.index + tok.length;
            }
            out += escapeHtml(line.slice(last));
            return out;
        }).join("\n");

        codeEl.innerHTML = rendered;
    }

    var LATEX_SYMBOLS = {
        "\\alpha": "α", "\\beta": "β", "\\gamma": "γ", "\\delta": "δ", "\\epsilon": "ε",
        "\\varepsilon": "ε", "\\zeta": "ζ", "\\eta": "η", "\\theta": "θ", "\\lambda": "λ",
        "\\mu": "μ", "\\nu": "ν", "\\xi": "ξ", "\\pi": "π", "\\rho": "ρ", "\\sigma": "σ",
        "\\tau": "τ", "\\phi": "φ", "\\varphi": "φ", "\\chi": "χ", "\\psi": "ψ", "\\omega": "ω",
        "\\Gamma": "Γ", "\\Delta": "Δ", "\\Theta": "Θ", "\\Lambda": "Λ", "\\Xi": "Ξ",
        "\\Pi": "Π", "\\Sigma": "Σ", "\\Phi": "Φ", "\\Psi": "Ψ", "\\Omega": "Ω",
        "\\sum": "∑", "\\prod": "∏", "\\int": "∫", "\\oint": "∮", "\\partial": "∂",
        "\\nabla": "∇", "\\infty": "∞", "\\leq": "≤", "\\le": "≤", "\\geq": "≥", "\\ge": "≥",
        "\\neq": "≠", "\\ne": "≠", "\\approx": "≈", "\\equiv": "≡", "\\sim": "∼",
        "\\times": "×", "\\div": "÷", "\\cdot": "·", "\\pm": "±", "\\mp": "∓",
        "\\to": "→", "\\rightarrow": "→", "\\leftarrow": "←", "\\leftrightarrow": "↔",
        "\\Rightarrow": "⇒", "\\Leftarrow": "⇐", "\\Leftrightarrow": "⇔",
        "\\in": "∈", "\\notin": "∉", "\\subset": "⊂", "\\subseteq": "⊆",
        "\\supset": "⊃", "\\supseteq": "⊇", "\\cup": "∪", "\\cap": "∩",
        "\\emptyset": "∅", "\\forall": "∀", "\\exists": "∃", "\\neg": "¬",
        "\\land": "∧", "\\lor": "∨", "\\cdots": "⋯", "\\ldots": "…", "\\dots": "…",
        "\\degree": "°", "\\circ": "∘", "\\perp": "⊥", "\\parallel": "∥", "\\angle": "∠"
    };

    function beautifyLatexOffline(rawTex) {
        var html = escapeHtml(rawTex.trim());
        // Replace \frac{a}{b} with stacked fraction (single-level safe)
        html = html.replace(/\\frac\{([^{}]+)\}\{([^{}]+)\}/g, function (_, num, den) {
            return '<span class="iris-frac"><span class="iris-frac-num">' + num + '</span><span class="iris-frac-den">' + den + "</span></span>";
        });
        // Replace \sqrt{x}
        html = html.replace(/\\sqrt\{([^{}]+)\}/g, function (_, inner) {
            return "√(" + inner + ")";
        });
        // Replace \text{...} / \mathrm{...} / \mathbf{...}
        html = html.replace(/\\(?:text|mathrm|operatorname)\{([^{}]+)\}/g, "$1");
        html = html.replace(/\\mathbf\{([^{}]+)\}/g, "<strong>$1</strong>");
        html = html.replace(/\\mathit\{([^{}]+)\}/g, "<em>$1</em>");
        // Replace known symbols
        Object.keys(LATEX_SYMBOLS).forEach(function (cmd) {
            var re = new RegExp(cmd.replace(/\\/g, "\\\\") + "(?![A-Za-z])", "g");
            html = html.replace(re, LATEX_SYMBOLS[cmd]);
        });
        // Superscripts / subscripts
        html = html.replace(/\^\{([^{}]+)\}/g, "<sup>$1</sup>");
        html = html.replace(/_\{([^{}]+)\}/g, "<sub>$1</sub>");
        html = html.replace(/\^([A-Za-z0-9])/g, "<sup>$1</sup>");
        html = html.replace(/_([A-Za-z0-9])/g, "<sub>$1</sub>");
        return html;
    }

    function renderMathElements() {
        var nodes = document.querySelectorAll(".iris-math-block, .iris-math-inline");
        var hasKatex = typeof window.katex === "object" && window.katex && typeof window.katex.render === "function";
        nodes.forEach(function (el) {
            var tex = el.getAttribute("data-tex") || el.textContent || "";
            var isDisplay = el.classList.contains("iris-math-block");
            if (hasKatex) {
                // Reserved slot for bundled KaTeX (M5)
                try {
                    window.katex.render(tex, el, { displayMode: isDisplay, throwOnError: false });
                    return;
                } catch (_) {
                    // Fallback gracefully below
                }
            }
            el.innerHTML = beautifyLatexOffline(tex);
        });
    }

    function renderSimpleFlowchartSvg(source) {
        var lines = source.split(/\r?\n/).map(function (l) { return l.trim(); }).filter(Boolean);
        if (lines.length === 0) return null;
        if (!/^(?:flowchart|graph)\s+(?:TD|TB|LR|RL|BT)/i.test(lines[0])) return null;
        var isHorizontal = /\s+(?:LR|RL)\b/i.test(lines[0]);
        var edgeRe = /^([A-Za-z0-9_]+)(?:\[([^\]]+)\]|\(([^)]+)\)|\{([^}]+)\})?\s*--+(?:>|\|([^|]+)\|-->)\s*([A-Za-z0-9_]+)(?:\[([^\]]+)\]|\(([^)]+)\)|\{([^}]+)\})?$/;
        var nodeLabels = {};
        var nodeOrder = [];
        var edges = [];

        function registerNode(id, label) {
            if (!nodeLabels[id]) {
                nodeLabels[id] = label || id;
                nodeOrder.push(id);
            } else if (label && nodeLabels[id] === id) {
                nodeLabels[id] = label;
            }
        }

        for (var i = 1; i < lines.length; i++) {
            var m = lines[i].match(edgeRe);
            if (!m) continue;
            registerNode(m[1], m[2] || m[3] || m[4]);
            registerNode(m[6], m[7] || m[8] || m[9]);
            edges.push({ from: m[1], to: m[6], label: m[5] || "" });
        }

        if (nodeOrder.length === 0 || edges.length === 0 || nodeOrder.length > 10) return null;

        var boxW = 136;
        var boxH = 40;
        var gap = 38;
        var pad = 16;
        var positions = {};
        nodeOrder.forEach(function (id, idx) {
            positions[id] = isHorizontal
                ? { x: pad + idx * (boxW + gap), y: pad + 12 }
                : { x: pad + 12, y: pad + idx * (boxH + gap) };
        });

        var totalW = isHorizontal ? pad * 2 + nodeOrder.length * (boxW + gap) - gap : boxW + pad * 2 + 24;
        var totalH = isHorizontal ? boxH + pad * 2 + 24 : pad * 2 + nodeOrder.length * (boxH + gap) - gap;

        var svg = '<svg viewBox="0 0 ' + totalW + " " + totalH + '" width="' + totalW + '" height="' + totalH + '" xmlns="http://www.w3.org/2000/svg">';
        svg += '<defs><marker id="iris-arr" markerWidth="8" markerHeight="8" refX="7" refY="4" orient="auto"><path d="M0,0 L8,4 L0,8 Z" fill="currentColor"/></marker></defs>';

        edges.forEach(function (e) {
            var p1 = positions[e.from];
            var p2 = positions[e.to];
            if (!p1 || !p2) return;
            var x1 = isHorizontal ? p1.x + boxW : p1.x + boxW / 2;
            var y1 = isHorizontal ? p1.y + boxH / 2 : p1.y + boxH;
            var x2 = isHorizontal ? p2.x : p2.x + boxW / 2;
            var y2 = isHorizontal ? p2.y + boxH / 2 : p2.y;
            svg += '<line x1="' + x1 + '" y1="' + y1 + '" x2="' + x2 + '" y2="' + y2 + '" stroke="currentColor" stroke-width="1.5" opacity="0.65" marker-end="url(#iris-arr)"/>';
        });

        nodeOrder.forEach(function (id) {
            var p = positions[id];
            var label = escapeHtml(nodeLabels[id].slice(0, 18));
            svg += '<rect x="' + p.x + '" y="' + p.y + '" width="' + boxW + '" height="' + boxH + '" rx="10" fill="none" stroke="currentColor" stroke-width="1.4" opacity="0.8"/>';
            svg += '<text x="' + (p.x + boxW / 2) + '" y="' + (p.y + boxH / 2 + 5) + '" text-anchor="middle" fill="currentColor" font-size="12" font-family="sans-serif">' + label + "</text>";
        });

        svg += "</svg>";
        return svg;
    }

    function enhanceMermaidBlocks() {
        var mermaidCodes = document.querySelectorAll("pre > code.language-mermaid");
        mermaidCodes.forEach(function (codeEl) {
            var pre = codeEl.parentElement;
            if (!pre || !pre.parentElement) return;
            var source = codeEl.textContent || "";
            var card = document.createElement("div");
            card.className = "iris-mermaid-card";

            var header = document.createElement("div");
            header.className = "iris-mermaid-header";
            header.textContent = "Mermaid 图表（离线结构视图）";
            card.appendChild(header);

            var svgMarkup = renderSimpleFlowchartSvg(source);
            if (svgMarkup) {
                var canvas = document.createElement("div");
                canvas.className = "iris-mermaid-canvas";
                canvas.innerHTML = svgMarkup;
                card.appendChild(canvas);
            }

            var details = document.createElement("details");
            details.className = "iris-mermaid-source";
            if (!svgMarkup) details.open = true;
            var summary = document.createElement("summary");
            summary.textContent = svgMarkup ? "查看 Mermaid 源码" : "当前语法暂不支持离线绘图，已保留源码";
            var srcPre = document.createElement("pre");
            var srcCode = document.createElement("code");
            srcCode.textContent = source;
            srcPre.appendChild(srcCode);
            details.appendChild(summary);
            details.appendChild(srcPre);
            card.appendChild(details);

            pre.parentElement.replaceChild(card, pre);
        });
    }

    function initStudyEnhancements() {
        enhanceMermaidBlocks();
        document.querySelectorAll("pre > code").forEach(highlightCodeBlock);
        renderMathElements();
    }

    if (document.readyState === "loading") {
        document.addEventListener("DOMContentLoaded", initStudyEnhancements);
    } else {
        initStudyEnhancements();
    }
})();

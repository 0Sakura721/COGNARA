package com.cognara.app.engine

import com.cognara.app.data.Course
import com.cognara.app.data.QuizQuestion
import com.cognara.app.data.Scene
import com.cognara.app.data.SceneType

/**
 * Offline single-file HTML export.
 *
 * The generated document is a plain file the user opens in any browser on
 * any device: all CSS/JS is inlined, nothing is fetched from the network,
 * and the app itself never renders it (COGNARA stays fully native). Every
 * piece of course text goes through [esc] before it lands in markup or in
 * an attribute, so a title like `<script>…` stays inert text.
 *
 * Features: cover + one slide per scene, prev/next buttons, keyboard
 * paging (←/→/PageUp/PageDown), a scene directory, light/dark themes
 * (follows the system, toggle in the header), and quiz questions that can
 * be answered and graded in place (single / multi / judge / fill).
 */
object HtmlExport {

    /** Escape text for HTML element and double-quoted attribute contexts. */
    fun esc(text: String): String = buildString(text.length + 16) {
        for (c in text) {
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&#39;")
                else -> append(c)
            }
        }
    }

    fun html(course: Course): String {
        val scenes = course.scenes.ifEmpty {
            listOf(Scene(title = course.title.ifBlank { "COGNARA 课堂" }, body = course.summary))
        }
        val quizTotal = scenes.sumOf { it.questions.size }
        val sb = StringBuilder(64 * 1024)
        sb.append("<!DOCTYPE html>\n<html lang=\"zh-CN\">\n<head>\n")
        sb.append("<meta charset=\"utf-8\">\n")
        sb.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n")
        sb.append("<title>").append(esc(course.title.ifBlank { "COGNARA 课堂" })).append("</title>\n")
        sb.append("<style>\n").append(CSS).append("\n</style>\n</head>\n<body>\n")

        // Header: title, quiz score, directory + theme toggles.
        sb.append("<header class=\"bar\">\n")
        sb.append("<div class=\"bar-title\">").append(esc(course.title.ifBlank { "COGNARA 课堂" })).append("</div>\n")
        if (quizTotal > 0) {
            sb.append("<div class=\"score\" id=\"score\">测验 0 / ").append(quizTotal).append("</div>\n")
        }
        sb.append("<button type=\"button\" class=\"bar-btn\" id=\"tocBtn\">目录</button>\n")
        sb.append("<button type=\"button\" class=\"bar-btn\" id=\"themeBtn\">深/浅色</button>\n")
        sb.append("</header>\n")
        sb.append("<div class=\"progress\"><div class=\"progress-fill\" id=\"progressFill\"></div></div>\n")

        // Directory drawer.
        sb.append("<nav class=\"toc\" id=\"toc\" hidden>\n")
        sb.append("<button type=\"button\" class=\"toc-item\" data-go=\"0\">封面</button>\n")
        scenes.forEachIndexed { index, scene ->
            sb.append("<button type=\"button\" class=\"toc-item\" data-go=\"").append(index + 1)
                .append("\">").append(index + 1).append(". ")
                .append(esc(scene.title.ifBlank { "场景 ${index + 1}" }))
                .append("（").append(esc(scene.type.label)).append("）</button>\n")
        }
        sb.append("</nav>\n")

        sb.append("<main id=\"deck\">\n")
        sb.append(coverSlide(course, scenes.size))
        scenes.forEachIndexed { index, scene -> sb.append(sceneSlide(scene, index)) }
        sb.append("</main>\n")

        sb.append("<footer class=\"bar foot\">\n")
        sb.append("<button type=\"button\" class=\"bar-btn\" id=\"prevBtn\">上一页</button>\n")
        sb.append("<div class=\"counter\" id=\"counter\">1 / ").append(scenes.size + 1).append("</div>\n")
        sb.append("<button type=\"button\" class=\"bar-btn\" id=\"nextBtn\">下一页</button>\n")
        sb.append("</footer>\n")
        sb.append("<script>\n").append(JS).append("\n</script>\n</body>\n</html>\n")
        return sb.toString()
    }

    private fun coverSlide(course: Course, sceneCount: Int): String {
        val sb = StringBuilder()
        sb.append("<section class=\"slide cover\">\n")
        sb.append("<div class=\"kicker\">COGNARA 课堂</div>\n")
        sb.append("<h1>").append(esc(course.title.ifBlank { "COGNARA 课堂" })).append("</h1>\n")
        if (course.topic.isNotBlank() && course.topic != course.title) {
            sb.append("<p class=\"topic\">").append(esc(course.topic)).append("</p>\n")
        }
        paragraphs(sb, course.summary)
        sb.append("<p class=\"meta\">共 ").append(sceneCount)
            .append(" 个场景 · 来源：").append(esc(course.source))
            .append(" · 离线文件，可用键盘 ← → 翻页</p>\n")
        sb.append("</section>\n")
        return sb.toString()
    }

    private fun sceneSlide(scene: Scene, index: Int): String {
        val sb = StringBuilder()
        sb.append("<section class=\"slide\">\n")
        sb.append("<div class=\"kicker\">").append(index + 1).append(" · ")
            .append(esc(scene.type.label)).append("</div>\n")
        sb.append("<h2>").append(esc(scene.title.ifBlank { "场景 ${index + 1}" })).append("</h2>\n")
        paragraphs(sb, SimDsl.stripFromBody(scene.body))
        if (scene.bullets.isNotEmpty()) {
            sb.append("<ul class=\"bullets\">\n")
            scene.bullets.forEach { sb.append("<li>").append(esc(it)).append("</li>\n") }
            sb.append("</ul>\n")
        }
        if (scene.formula.isNotBlank()) {
            sb.append("<div class=\"formula\">").append(esc(scene.formula)).append("</div>\n")
        }
        if (scene.type == SceneType.SIM) {
            sb.append("<p class=\"note\">交互仿真在离线版中以文字呈现")
            if (scene.simKind.isNotBlank()) {
                sb.append("（仿真类型：").append(esc(scene.simKind)).append("）")
            }
            sb.append("，动手操作请回到 COGNARA App。</p>\n")
        }
        if (scene.code.isNotBlank()) {
            sb.append("<pre class=\"code\"><code>").append(esc(scene.code)).append("</code></pre>\n")
        }
        if (scene.mindNodes.isNotEmpty()) {
            sb.append("<div class=\"chips\">\n")
            scene.mindNodes.forEach {
                sb.append("<span class=\"chip\">").append(esc(it)).append("</span>\n")
            }
            sb.append("</div>\n")
        }
        if (scene.milestones.isNotEmpty()) {
            sb.append("<ul class=\"milestones\">\n")
            scene.milestones.forEach { milestone ->
                sb.append("<li><label><input type=\"checkbox\"")
                if (milestone.done) sb.append(" checked")
                sb.append("> <strong>").append(esc(milestone.title)).append("</strong>")
                if (milestone.detail.isNotBlank()) {
                    sb.append(" — ").append(esc(milestone.detail))
                }
                sb.append("</label></li>\n")
            }
            sb.append("</ul>\n")
        }
        if (scene.gamePairs.isNotEmpty()) {
            sb.append("<div class=\"pairs\">\n")
            scene.gamePairs.forEach { pair ->
                val left = pair.substringBefore('=').trim()
                val right = pair.substringAfter('=', "").trim()
                sb.append("<div class=\"pair\"><span>").append(esc(left)).append("</span>")
                if (right.isNotEmpty()) {
                    sb.append("<button type=\"button\" class=\"reveal\" data-answer=\"")
                        .append(esc(right)).append("\">显示配对</button>")
                }
                sb.append("</div>\n")
            }
            sb.append("</div>\n")
        }
        scene.questions.forEachIndexed { qi, question ->
            sb.append(questionBlock(question, qi))
        }
        if (scene.narration.isNotBlank()) {
            sb.append("<div class=\"narration\"><span class=\"narration-label\">老师讲解</span>")
            paragraphs(sb, scene.narration)
            sb.append("</div>\n")
        }
        sb.append("</section>\n")
        return sb.toString()
    }

    private fun questionBlock(question: QuizQuestion, index: Int): String {
        val kind = question.kind.uppercase()
        val sb = StringBuilder()
        sb.append("<div class=\"q\" data-kind=\"").append(esc(kind)).append("\"")
        if (kind == "FILL") {
            sb.append(" data-fill=\"").append(esc(question.fillAnswer)).append("\"")
        } else {
            sb.append(" data-answer=\"")
                .append(question.answer.sorted().joinToString(","))
                .append("\"")
        }
        sb.append(">\n")
        val kindLabel = when (kind) {
            "MULTI" -> "多选"
            "JUDGE" -> "判断"
            "FILL" -> "填空"
            else -> "单选"
        }
        sb.append("<p class=\"q-prompt\"><span class=\"q-kind\">").append(kindLabel)
            .append("</span> ").append(index + 1).append(". ")
            .append(esc(question.prompt)).append("</p>\n")
        if (kind == "FILL") {
            sb.append("<input type=\"text\" class=\"fill-input\" placeholder=\"输入你的答案\" autocomplete=\"off\">\n")
        } else {
            val options = question.options.ifEmpty {
                if (kind == "JUDGE") listOf("对", "错") else emptyList()
            }
            sb.append("<div class=\"opts\">\n")
            options.forEachIndexed { oi, option ->
                sb.append("<button type=\"button\" class=\"opt\" data-index=\"").append(oi)
                    .append("\"><span class=\"opt-letter\">").append('A' + oi)
                    .append("</span> ").append(esc(option)).append("</button>\n")
            }
            sb.append("</div>\n")
        }
        sb.append("<div class=\"q-actions\"><button type=\"button\" class=\"check\">判分</button>")
        sb.append("<span class=\"result\" hidden></span></div>\n")
        if (question.explanation.isNotBlank()) {
            sb.append("<p class=\"explanation\" hidden>解析：")
                .append(esc(question.explanation)).append("</p>\n")
        }
        sb.append("</div>\n")
        return sb.toString()
    }

    private fun paragraphs(sb: StringBuilder, text: String) {
        text.split('\n').map { it.trim() }.filter { it.isNotEmpty() }.forEach { line ->
            sb.append("<p>").append(esc(line)).append("</p>\n")
        }
    }

    // NOTE: CSS/JS below intentionally avoid the '$' character so the raw
    // strings need no interpolation escapes.
    private val CSS = """
        :root{
          --bg:#f6f7fb; --surface:#ffffff; --text:#17202e; --muted:#5b6a7d;
          --accent:#2f6fed; --accent-soft:#e3edff; --border:#d9e0ec;
          --good:#177245; --bad:#c0392b; --code-bg:#eef1f7;
        }
        @media (prefers-color-scheme: dark){
          :root:not([data-theme="light"]){
            --bg:#10151d; --surface:#1a212d; --text:#e8edf5; --muted:#9aa8ba;
            --accent:#6ea8ff; --accent-soft:#22365c; --border:#2c3748;
            --good:#4cc38a; --bad:#ff8a7a; --code-bg:#141b26;
          }
        }
        :root[data-theme="dark"]{
          --bg:#10151d; --surface:#1a212d; --text:#e8edf5; --muted:#9aa8ba;
          --accent:#6ea8ff; --accent-soft:#22365c; --border:#2c3748;
          --good:#4cc38a; --bad:#ff8a7a; --code-bg:#141b26;
        }
        *{box-sizing:border-box}
        body{margin:0;background:var(--bg);color:var(--text);
          font-family:-apple-system,"PingFang SC","Microsoft YaHei",sans-serif;
          line-height:1.65}
        .bar{display:flex;align-items:center;gap:10px;padding:10px 16px;
          background:var(--surface);border-bottom:1px solid var(--border);
          position:sticky;top:0;z-index:5}
        .bar.foot{border-bottom:none;border-top:1px solid var(--border);
          position:sticky;bottom:0;justify-content:space-between}
        .bar-title{font-weight:700;flex:1;min-width:0;overflow:hidden;
          text-overflow:ellipsis;white-space:nowrap}
        .bar-btn{border:1px solid var(--border);background:var(--surface);
          color:var(--text);border-radius:999px;padding:6px 14px;cursor:pointer;
          font-size:14px}
        .bar-btn:hover{border-color:var(--accent);color:var(--accent)}
        .score{color:var(--muted);font-size:14px;white-space:nowrap}
        .counter{color:var(--muted);font-size:14px}
        .progress{height:4px;background:var(--border)}
        .progress-fill{height:100%;background:var(--accent);width:0;transition:width .2s}
        .toc{position:fixed;inset:52px auto 0 0;width:min(320px,85vw);z-index:6;
          background:var(--surface);border-right:1px solid var(--border);
          padding:12px;overflow:auto}
        .toc-item{display:block;width:100%;text-align:left;border:none;background:none;
          color:var(--text);padding:10px;border-radius:10px;cursor:pointer;font-size:15px}
        .toc-item:hover,.toc-item.active{background:var(--accent-soft)}
        main{max-width:860px;margin:0 auto;padding:20px 16px 32px}
        .slide{display:none;background:var(--surface);border:1px solid var(--border);
          border-radius:18px;padding:28px;min-height:55vh}
        .slide.active{display:block}
        .cover{text-align:left;padding-top:56px}
        .kicker{color:var(--accent);font-size:13px;font-weight:700;letter-spacing:.08em}
        h1{font-size:34px;line-height:1.3;margin:10px 0}
        h2{font-size:26px;line-height:1.35;margin:8px 0 14px}
        .topic{color:var(--muted)}
        .meta{color:var(--muted);font-size:14px;margin-top:28px}
        .bullets li{margin:8px 0}
        .formula{background:var(--accent-soft);border-radius:12px;padding:14px 18px;
          font-size:19px;text-align:center;margin:16px 0;overflow-x:auto}
        .code{background:var(--code-bg);border-radius:12px;padding:16px;overflow-x:auto;
          font-family:ui-monospace,Consolas,monospace;font-size:14px;line-height:1.55}
        .chips{display:flex;flex-wrap:wrap;gap:8px;margin:14px 0}
        .chip{background:var(--accent-soft);border-radius:999px;padding:5px 13px}
        .milestones{list-style:none;padding:0}
        .milestones li{margin:10px 0}
        .pairs{display:grid;gap:10px;margin:14px 0}
        .pair{display:flex;justify-content:space-between;gap:12px;align-items:center;
          border:1px solid var(--border);border-radius:12px;padding:10px 14px}
        .reveal{border:1px solid var(--accent);color:var(--accent);background:none;
          border-radius:999px;padding:4px 12px;cursor:pointer;white-space:nowrap}
        .note{color:var(--muted);font-size:14px}
        .narration{margin-top:22px;border-top:1px dashed var(--border);padding-top:14px;
          color:var(--muted)}
        .narration-label{font-size:12px;font-weight:700;color:var(--accent);
          letter-spacing:.08em}
        .q{border:1px solid var(--border);border-radius:14px;padding:16px;margin:16px 0}
        .q-kind{background:var(--accent-soft);color:var(--accent);border-radius:6px;
          padding:1px 8px;font-size:12px;font-weight:700}
        .opts{display:grid;gap:9px;margin:12px 0}
        .opt{text-align:left;border:1px solid var(--border);background:var(--surface);
          color:var(--text);border-radius:11px;padding:10px 14px;cursor:pointer;
          font-size:15px}
        .opt.selected{border-color:var(--accent);background:var(--accent-soft)}
        .opt-letter{font-weight:700;color:var(--accent)}
        .fill-input{width:100%;padding:10px 14px;border:1px solid var(--border);
          border-radius:11px;background:var(--surface);color:var(--text);font-size:15px;
          margin:10px 0}
        .q-actions{display:flex;align-items:center;gap:14px;margin-top:10px}
        .check{border:none;background:var(--accent);color:#fff;border-radius:999px;
          padding:7px 20px;cursor:pointer;font-size:14px}
        .result.good{color:var(--good);font-weight:700}
        .result.bad{color:var(--bad);font-weight:700}
        .explanation{color:var(--muted);margin:10px 0 0}
        @media print{
          .bar,.progress,.toc{display:none}
          .slide{display:block;margin-bottom:18px;min-height:0}
        }
    """.trimIndent()

    private val JS = """
        (function(){
          var slides = Array.prototype.slice.call(document.querySelectorAll('.slide'));
          var tocItems = Array.prototype.slice.call(document.querySelectorAll('.toc-item'));
          var counter = document.getElementById('counter');
          var fill = document.getElementById('progressFill');
          var toc = document.getElementById('toc');
          var current = 0;
          function show(index){
            current = Math.max(0, Math.min(slides.length - 1, index));
            slides.forEach(function(slide, i){
              slide.classList.toggle('active', i === current);
            });
            tocItems.forEach(function(item, i){
              item.classList.toggle('active', i === current);
            });
            counter.textContent = (current + 1) + ' / ' + slides.length;
            fill.style.width = ((current + 1) * 100 / slides.length) + '%';
            window.scrollTo(0, 0);
          }
          document.getElementById('prevBtn').addEventListener('click', function(){ show(current - 1); });
          document.getElementById('nextBtn').addEventListener('click', function(){ show(current + 1); });
          document.getElementById('tocBtn').addEventListener('click', function(){
            toc.hidden = !toc.hidden;
          });
          tocItems.forEach(function(item){
            item.addEventListener('click', function(){
              show(parseInt(item.getAttribute('data-go'), 10) || 0);
              toc.hidden = true;
            });
          });
          document.getElementById('themeBtn').addEventListener('click', function(){
            var root = document.documentElement;
            var dark = root.getAttribute('data-theme') === 'dark' ||
              (!root.getAttribute('data-theme') &&
               window.matchMedia('(prefers-color-scheme: dark)').matches);
            root.setAttribute('data-theme', dark ? 'light' : 'dark');
          });
          document.addEventListener('keydown', function(event){
            if (event.target && (event.target.tagName === 'INPUT' ||
                event.target.tagName === 'TEXTAREA')) return;
            if (event.key === 'ArrowRight' || event.key === 'PageDown') show(current + 1);
            else if (event.key === 'ArrowLeft' || event.key === 'PageUp') show(current - 1);
            else if (event.key === 'Home') show(0);
            else if (event.key === 'End') show(slides.length - 1);
          });
          function normalize(text){
            return (text || '').trim().toLowerCase()
              .replace(/\s+/g, '').replace(/。/g, '').replace(/，/g, ',');
          }
          function updateScore(){
            var score = document.getElementById('score');
            if (!score) return;
            var questions = document.querySelectorAll('.q');
            var correct = document.querySelectorAll('.q[data-correct="1"]').length;
            score.textContent = '测验 ' + correct + ' / ' + questions.length;
          }
          document.querySelectorAll('.q').forEach(function(question){
            var kind = question.getAttribute('data-kind');
            question.querySelectorAll('.opt').forEach(function(option){
              option.addEventListener('click', function(){
                if (kind === 'MULTI') {
                  option.classList.toggle('selected');
                } else {
                  question.querySelectorAll('.opt').forEach(function(other){
                    other.classList.remove('selected');
                  });
                  option.classList.add('selected');
                }
              });
            });
            question.querySelector('.check').addEventListener('click', function(){
              var ok = false;
              if (kind === 'FILL') {
                var input = question.querySelector('.fill-input');
                ok = normalize(input.value).length > 0 &&
                  normalize(input.value) === normalize(question.getAttribute('data-fill'));
              } else {
                var picked = [];
                question.querySelectorAll('.opt.selected').forEach(function(option){
                  picked.push(option.getAttribute('data-index'));
                });
                picked.sort();
                ok = picked.length > 0 &&
                  picked.join(',') === (question.getAttribute('data-answer') || '');
              }
              question.setAttribute('data-correct', ok ? '1' : '0');
              var result = question.querySelector('.result');
              result.hidden = false;
              result.className = 'result ' + (ok ? 'good' : 'bad');
              result.textContent = ok ? '回答正确' : '回答不正确，再想想';
              var explanation = question.querySelector('.explanation');
              if (explanation) explanation.hidden = false;
              updateScore();
            });
          });
          document.querySelectorAll('.reveal').forEach(function(button){
            button.addEventListener('click', function(){
              button.textContent = button.getAttribute('data-answer');
              button.disabled = true;
            });
          });
          show(0);
        })();
    """.trimIndent()
}

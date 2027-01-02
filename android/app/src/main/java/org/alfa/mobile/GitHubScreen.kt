package org.alfa.mobile

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.semantics.Role as Kind

/** On the main thread: a sheet that draws itself for the first time would miss a change from another one. */
internal suspend fun tried(onTrouble: (Trouble?) -> Unit, work: suspend () -> Unit) = withContext(Dispatchers.Main) {
    onTrouble(null)
    try { work() } catch (e: CancellationException) { throw e } catch (e: Trouble) { onTrouble(e) } catch (e: Exception) { onTrouble(Trouble(Trouble.Kind.OTHER, e.javaClass.simpleName)) }
}

@Composable
internal fun Failed(e: Trouble?) { if (e != null) Column(Modifier.padding(horizontal = 4.dp)) { Text(e.title(lang), color = palette.error, style = MaterialTheme.typography.bodyMedium); if (e.say.isNotBlank()) Text(e.say, color = palette.muted, style = MaterialTheme.typography.bodySmall.said) } }

@Composable
internal fun Big(text: String, enabled: Boolean = true, busy: Boolean = false, onClick: () -> Unit) = Button(onClick, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled && !busy, RoundedCornerShape(16.dp)) {
    if (busy) CircularProgressIndicator(Modifier.size(20.dp), palette.accent, 2.dp) else Text(text)
}

/** Connecting the person's own GitHub account: by a code typed on github.com, or by a token they made. */
@Composable
internal fun GitHubScreen(desk: Desk, go: (Screen) -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    val copy = rememberCopy()
    // Not saveable: a token must not reach the state the system writes to disk.
    var token by remember { mutableStateOf("") }
    var client by rememberSaveable { mutableStateOf(desk.choices.client) }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    var leaving by rememberSaveable { mutableStateOf(false) }
    var own by rememberSaveable { mutableStateOf(false) }
    var picking by rememberSaveable { mutableStateOf(false) }
    val app = desk.choices.client.ifBlank { GITHUB_CLIENT }
    fun open(url: String) { runCatching { links.openUri(url) } }
    Column(Modifier.fillMaxSize()) {
        TopBar("GitHub", onBack)
        Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp).widthIn(max = WIDE).align(Alignment.CenterHorizontally), Arrangement.spacedBy(14.dp)) {
            val me = desk.account
            val code = desk.signing
            if (me != null) {
                Card { Row(Modifier.padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    Icon(Icons.check, null, Modifier.size(24.dp), tint = palette.accent)
                    Column(Modifier.weight(1f)) { Text(me.login, style = MaterialTheme.typography.titleMedium.said); Small(if (me.app) t("بە چوونەژوورەوەی GitHub بەستراوە", "Connected by signing in") else t("بە تۆکنێک بەستراوە کە خۆت دروستت کردووە", "Connected by a token you made")) }
                } }
                Text(t("ئەلفا ڕیپۆکە دادەبەزێنێتە سەر مۆبایلەکەت و لە لقێکی جیادا کار دەکات. هیچ شتێک ناچێتە GitHub تا خۆت دوگمەکەی دانەگریت، و هەرگیز خۆی تێکەڵی لقی سەرەکی ناکات.", "Alfa brings the repository to your phone and works on a branch of its own. Nothing goes to GitHub until you press the button, and Alfa never merges."), color = palette.muted)
                Big(t("ڕیپۆیەک هەڵبژێرە", "Choose a repository")) { picking = true }
                OutlinedButton({ open(if (me.app) "https://github.com/settings/installations" else "https://github.com/settings/personal-access-tokens") }, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Text(t("دیاریکردنی ئەوەی ئەلفا دەیبینێت", "Change what Alfa may see")) }
                TextButton({ leaving = true }, colors = ButtonDefaults.textButtonColors(contentColor = palette.error)) { Text(t("پچڕاندن", "Disconnect")) }
            } else if (code != null) Waiting(desk) else {
                Text(t("GitHub ببەستەوە تا ئەلفا لە ڕیپۆکانی خۆتدا کار بکات: کۆد بخوێنێتەوە، لە لقێکی جیادا بیگۆڕێت و داواکاری تێکەڵکردن ئامادە بکات.", "Connect GitHub so Alfa can work in your own repositories: read the code, change it on a separate branch, and prepare a pull request."), color = palette.muted)
                if (app.isNotBlank()) Big(t("چوونەژوورەوە بە GitHub", "Sign in with GitHub")) { trouble = null; desk.signIn(app) }
                Card { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp)) {
                    Text(t("بە تۆکنێک", "With a token"), style = MaterialTheme.typography.titleMedium)
                    Small(t("١. پەڕەکە بکەرەوە، مۆڵەتەکان ئامادەن.\n٢. لە «\u2068Repository access\u2069» ئەو ڕیپۆیانە هەڵبژێرە کە دەتەوێت.\n٣. «\u2068Generate token\u2069» دابگرە و لێرە دایبنێ.", "1. Open the page; the permissions are already filled in.\n2. Under \"Repository access\", choose the repositories you want.\n3. Press \"Generate token\" and paste it here."))
                    OutlinedButton({ open(GITHUB_TOKEN_PAGE) }, Modifier.heightIn(min = 48.dp), shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, palette.line)) { Icon(Icons.globe, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(t("پەڕەی تۆکن بکەرەوە", "Open the token page")) }
                    val label = t("تۆکن", "Token")
                    OutlinedTextField(token, { token = it.take(500) }, Modifier.fillMaxWidth().semantics { contentDescription = label }, label = { Text(label) }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password), shape = RoundedCornerShape(14.dp))
                    Big(t("بیبەستەوە", "Connect"), token.isNotBlank(), busy) { busy = true; scope.launch { tried({ trouble = it }) { desk.token(token); token = "" }; busy = false } }
                } }
                Failed(trouble ?: desk.signTrouble)
                Small(t("تۆکنەکە بە Keystoreی ئەندرۆید کۆد دەکرێت و لەسەر ئەم مۆبایلە دەمێنێتەوە. لە چات و فایلەکاندا دەرناکەوێت.", "The token is encrypted with Android's Keystore and stays on this phone. It never appears in chats or files."))
                TextButton({ own = !own }) { Text(t("GitHub App تایبەت بە خۆت", "Your own GitHub App")) }
                if (own) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Small(t("ئەگەر GitHub Appێکت تۆمار کردووە و Device Flowی چالاکە، Client IDی لێرە بنووسە، چوونەژوورەوە بە یەک دوگمە دەبێت. نهێنی نییە.", "If you registered a GitHub App with Device Flow on, enter its Client ID here and signing in becomes one button. It is not a secret."))
                    OutlinedTextField(client, { client = it.filter { c -> c in '0'..'9' || c in 'a'..'z' || c in 'A'..'Z' || c == '.' }.take(60) }, Modifier.fillMaxWidth(), label = { Text("Client ID") }, singleLine = true, textStyle = LocalTextStyle.current.copy(textDirection = TextDirection.Ltr), shape = RoundedCornerShape(14.dp))
                    OutlinedButton({ desk.choose(desk.choices.copy(client = client)) }, enabled = client != desk.choices.client && (client.isEmpty() || client.length >= 10), shape = RoundedCornerShape(14.dp)) { Text(t("هەڵگرتن", "Save")) }
                }
            }
        }
    }
    if (picking) RepoSheet(desk, { picking = false }) { done -> picking = false; if (done) go(Screen.CHAT) }
    if (leaving) Confirm(t("GitHub بپچڕێنرێت؟", "Disconnect GitHub?"), t("تۆکنەکە لە مۆبایلەکە دەسڕێتەوە. چات و گۆڕانکارییەکانت دەمێننەوە. بۆ ئەوەی بە تەواوی بوەستێنرێت، لە GitHubیش بیسڕەوە.", "The token is deleted from the phone. Your chats and changes stay. To end it completely, revoke it on GitHub too."), t("بیپچڕێنە", "Disconnect"), true, { leaving = false }) { desk.signOut() }
}

/** The code to type on GitHub's page, until GitHub says that it was. */
@Composable
internal fun Waiting(desk: Desk) {
    val code = desk.signing ?: return
    val copy = rememberCopy()
    val links = LocalUriHandler.current
    fun open(url: String) { runCatching { links.openUri(url) } }
    Text(t("ئەم کۆدە لە پەڕەی GitHub بنووسە", "Type this code on GitHub's page"), style = MaterialTheme.typography.titleMedium)
    Card { Text("\u2066${code.user}\u2069", Modifier.fillMaxWidth().padding(20.dp), style = MaterialTheme.typography.headlineLarge.copy(fontFamily = Mono.fontFamily, textDirection = TextDirection.Ltr), textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
    Big(t("لەبەری بگرەوە و github.com بکەرەوە", "Copy it and open github.com")) { copy(code.user); open(code.page) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(Modifier.size(16.dp), palette.accent, 2.dp); Small(t("چاوەڕێی پەسەندکردنتە. تەنها ئەگەر خۆت داوات کردووە کۆدەکە بنووسە.", "Waiting for you to approve it. Type the code only if you asked for it yourself.")) }
    TextButton({ desk.cancelSign() }) { Text(t("پاشگەزبوونەوە", "Cancel")) }
}

/** The repositories the connection reaches, the latest first. onClose: whether one was chosen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RepoSheet(desk: Desk, onConnect: () -> Unit, onClose: (Boolean) -> Unit) {
    val l = lang
    val links = LocalUriHandler.current
    var query by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Repo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    LaunchedEffect(Unit) {
        tried({ trouble = it }) {
            for (page in 1..10) {
                val next = withContext(Dispatchers.IO) { desk.hub.repos(page) }
                found = (found + next).distinctBy { it.number }
                if (next.size < 100) break
            }
        }
        withContext(Dispatchers.Main) { loading = false }
    }
    val scope = rememberCoroutineScope()
    /** One that was named in full, or whose address was pasted. */
    val named = Regex("(?:https?://)?(?:www\\.)?(?:github\\.com/)?([A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}?)(?:\\.git)?(?:/.*)?").matchEntire(query.trim())?.groupValues?.get(1)
    val words = (named ?: query).lowercase().split(' ').filter { it.isNotBlank() }
    val recent = desk.repoList.map { it.number }
    val seen = found.filter { r -> words.all { it in r.name.lowercase() } }.sortedBy { r -> recent.indexOf(r.number).let { if (it < 0) Int.MAX_VALUE else it } }
    ModalBottomSheet({ onClose(false) }, sheetState = rememberModalBottomSheetState(true), sheetMaxWidth = WIDE, shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), containerColor = palette.sheet, contentColor = palette.ink) {
        Column(Modifier.fillMaxHeight(0.85f).padding(horizontal = 12.dp), Arrangement.spacedBy(8.dp)) {
            Text(t("ڕیپۆیەک هەڵبژێرە", "Choose a repository"), Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.titleLarge)
            SearchField(query, t("گەڕان، یان owner/name و بەستەر", "Search, or owner/name or a link")) { query = it }
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth().padding(8.dp))
            Failed(trouble)
            if (trouble?.kind == Trouble.Kind.GITHUB_KEY) TextButton(onConnect) { Text(t("دووبارە بیبەستەوە", "Connect again")) }
            LazyColumn(Modifier.weight(1f)) {
                if (named != null && found.none { it.name.equals(named, true) }) item {
                    Option("\u2068$named\u2069", t("لە GitHub بیهێنە", "Get it from GitHub"), Icons.plus, enabled = !loading) { scope.launch { loading = true; tried({ trouble = it }) { desk.enter(withContext(Dispatchers.IO) { desk.hub.repo(named) }); onClose(true) }; loading = false } }
                }
                items(seen, { it.number }) { r ->
                    val facts = listOfNotNull(if (r.private) t("تایبەت", "Private") else t("گشتی", "Public"), "\u2068${r.branch}\u2069", if (r.size >= 1000) l.num(r.size / 1000) + " MB" else null, if (r.push) null else t("تەنها خوێندنەوە", "Read only"))
                    Option(r.name, facts.joinToString(" · "), if (r.private) Icons.key else Icons.branch) { desk.enter(r); onClose(true) }
                }
                if (!loading && seen.isEmpty() && trouble == null && named == null) item {
                    // Signing in says who you are. What Alfa may see is decided where its GitHub App is installed.
                    Small(if (found.isEmpty() && desk.account?.app == true) t("هێشتا ڕێگەت بە هیچ ڕیپۆیەک نەداوە. لە GitHub ئەپی ئەلفا دابمەزرێنە و ڕیپۆکانت هەڵبژێرە، پاشان ئەم لیستە دووبارە بکەرەوە.", "You have not allowed any repository yet. Install Alfa's app on GitHub, choose your repositories there, then open this list again.")
                        else t("هیچ ڕیپۆیەک نەدۆزرایەوە.", "No repository was found."), Modifier.padding(14.dp))
                }
                item { TextButton({ runCatching { links.openUri(if (desk.account?.app == true) "https://github.com/settings/installations" else "https://github.com/settings/personal-access-tokens") } }) { Text(t("ڕیپۆکەم لێرە نییە", "My repository is not here")) } }
            }
        }
    }
}

private fun Follow.say(l: Lang) = when (how) {
    null -> if (round == 0) l.of("چاوەڕێی پشکنینەکانە", "Waiting for the checks") else l.of("چاککردنەوەی ${l.num(round)} لە ${l.num(3)}", "Repair $round of 3")
    Follow.How.GREEN -> l.of("هەموو پشکنینەکان سەرکەوتن. تێکەڵکردن بڕیاری خۆتە.", "All checks passed. Merging is your decision.")
    Follow.How.TIRED -> l.of("دوای سێ چاککردنەوە هێشتا شکست دەهێنن. سەیری لۆگەکان بکە.", "Still failing after three repairs. Look at the logs.")
    Follow.How.LATE -> l.of("دوای ٤٠ خولەک وەستا، پشکنینەکان هێشتا تەواو نەبوون.", "Stopped after 40 minutes; the checks had not finished.")
    Follow.How.GUARDED -> l.of("چاککردنەوەکە دەستی لە فایلەکانی خودی پشکنینەکان دا، بۆیە نەنێردرا. خۆت سەیری بکە.", "The repair touched the files that run the checks, so it was not sent. Look at it yourself.")
    Follow.How.NOTHING -> l.of("ئەلفا هیچ شتێکی نەدۆزییەوە چاکی بکات.", "Alfa found nothing to change.")
    Follow.How.MOVED -> l.of("لقەکە لە GitHub گۆڕا یان داواکارییەکە داخرا، بۆیە وەستا.", "The branch changed on GitHub or the pull request was closed, so it stopped.")
    Follow.How.UNCHECKED -> l.of("هیچ پشکنینێک دەستی پێ نەکرد.", "No check started.")
    Follow.How.FAILED -> l.of("نەتوانرا بەردەوام بێت.", "It could not go on.")
    Follow.How.STOPPED -> l.of("وەستێنرا.", "Stopped.")
}

/** Where a repository chat stands, above the message field. */
@Composable
internal fun RepoBar(desk: Desk, talk: Talk, go: (Screen) -> Unit) {
    val l = lang
    val repo = desk.repo(talk.project) ?: return
    var work by rememberSaveable(talk.id) { mutableStateOf(false) }
    var branches by rememberSaveable(talk.id) { mutableStateOf(false) }
    val s = desk.standing[talk.id]
    val f = desk.follows[talk.id]
    val begun = talk.turns.isNotEmpty()
    val say = when {
        !begun -> t("لە لقی ", "From branch ") + "\u2068${desk.bases[talk.id] ?: repo.branch}\u2069"
        f != null && f.how == null -> f.say(l)
        !s?.pending.isNullOrEmpty() -> l.of("${l.num(s!!.pending.size)} فایل گۆڕاون و نەنێردراون", if (s!!.pending.size == 1) "1 changed file, not sent" else "${s.pending.size} changed files, not sent")
        s != null && s.work.pull > 0 -> "#${l.num(s.work.pull)}" + when { s.pull?.merged == true -> t("، تێکەڵ کرا", ", merged"); s.pull?.open == false -> t("، داخراوە", ", closed"); s.red -> t("، پشکنینێک شکستی هێنا", ", a check failed"); s.waiting -> t("، پشکنینەکان کار دەکەن", ", checks are running"); s.green -> t("، پشکنینەکان سەرکەوتن", ", checks passed"); else -> "" }
        else -> t("هیچ گۆڕانکارییەک نییە", "No changes")
    }
    Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 8.dp), Alignment.Center) {
        Row(Modifier.widthIn(max = WIDE).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.soft).clickable(role = Kind.Button) { if (begun) work = true else branches = true }.heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            Icon(if ((s?.work?.pull ?: 0) > 0) Icons.merge else Icons.branch, null, Modifier.size(20.dp), tint = if (s?.red == true) palette.error else palette.accent)
            Column(Modifier.weight(1f)) {
                Text(repo.name, style = MaterialTheme.typography.labelMedium.said, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(say, color = palette.muted, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (f != null && f.how == null) CircularProgressIndicator(Modifier.size(16.dp), palette.accent, 2.dp) else Icon(Icons.next, null, Modifier.size(16.dp), tint = palette.muted)
        }
    }
    if (branches) BranchSheet(desk, repo, desk.bases[talk.id] ?: repo.branch) { branches = false }
    if (work) WorkSheet(desk, talk, repo, { work = false; go(Screen.GITHUB) }) { work = false }
}

@Composable
private fun BranchSheet(desk: Desk, repo: Repo, now: String, onClose: () -> Unit) {
    var all by remember { mutableStateOf<List<String>?>(null) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(Unit) { tried({ trouble = it }) { all = withContext(Dispatchers.IO) { desk.hub.branches(repo.name) } } }
    Sheet(t("لە کام لقەوە دەست پێ بکات؟", "Start from which branch?"), onClose) {
        Failed(trouble)
        if (all == null && trouble == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(14.dp))
        if (all.orEmpty().size > 8) SearchField(query, t("گەڕان لە لقەکان", "Search branches")) { query = it }
        all.orEmpty().filter { query.trim().lowercase() in it.lowercase() }.sortedByDescending { it == now }.take(60).forEach { b -> Option(b, "", Icons.branch, b == now) { desk.base(b); onClose() } }
        Small(t("گۆڕانکارییەکان دەچنە لقێکی نوێی ئەم چاتە، نەک ئەم لقە.", "Changes go to a new branch of this chat, not to this one."), Modifier.padding(14.dp))
    }
}

/** What this chat changed, and the way to GitHub. Nothing leaves the phone before a button here is pressed. */
@Composable
private fun WorkSheet(desk: Desk, talk: Talk, repo: Repo, onConnect: () -> Unit, onClose: () -> Unit) {
    val l = lang
    val scope = rememberCoroutineScope()
    val links = LocalUriHandler.current
    val s = desk.standing[talk.id]
    val f = desk.follows[talk.id]
    var title by rememberSaveable { mutableStateOf(talk.title.take(100)) }
    var body by rememberSaveable { mutableStateOf(talk.turns.lastOrNull { !it.sample && it.answer.isNotBlank() }?.answer.orEmpty().take(4000)) }
    var busy by remember { mutableStateOf(false) }
    var trouble by remember { mutableStateOf<Trouble?>(null) }
    var look by remember { mutableStateOf<Change?>(null) }
    var clash by remember { mutableStateOf<List<String>>(emptyList()) }
    val working = desk.busy(talk.id)
    val following = f != null && f.how == null
    fun run(work: suspend () -> Unit) { busy = true; scope.launch { tried({ trouble = it }, work); busy = false } }
    LaunchedEffect(talk.id) { if (desk.account != null && !s?.work?.branch.isNullOrEmpty()) run { desk.ask(talk) } }
    Sheet(repo.name, onClose) {
        Column(Modifier.padding(horizontal = 8.dp), Arrangement.spacedBy(12.dp)) {
            if (s == null) { Small(t("ئەم چاتە هێشتا دەستی لە ڕیپۆکە نەداوە.", "This chat has not touched the repository yet.")); return@Column }
            Small(if (s.work.branch.isEmpty()) t("لە \u2068${s.work.from}\u2069 وە", "From \u2068${s.work.from}\u2069") else "\u2066${s.work.from} ← ${s.work.branch}\u2069")
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Failed(trouble)
            if (trouble?.kind == Trouble.Kind.GITHUB_KEY || desk.account == null) TextButton(onConnect) { Text(t("GitHub ببەستەوە", "Connect GitHub")) }

            if (s.work.pull > 0) Card { Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.merge, null, Modifier.size(20.dp), tint = palette.accent)
                    Text(t("داواکاری تێکەڵکردن", "Pull request") + " #" + l.num(s.work.pull), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    s.pull?.let { Small(if (it.merged) t("تێکەڵ کرا", "Merged") else if (!it.open) t("داخراوە", "Closed") else if (it.draft) t("ڕەشنووس", "Draft") else t("کراوە", "Open")) }
                }
                if (s.pull?.clash == true) Small(t("لەگەڵ لقی سەرەکی ناگونجێت؛ لە GitHub چارەی بکە.", "It conflicts with the base branch; settle that on GitHub."), color = palette.error)
                s.checks?.forEach { c -> Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(c.url.startsWith("https://"), role = Kind.Button) { runCatching { links.openUri(c.url) } }.heightIn(min = 36.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                    when (c.good) { null -> CircularProgressIndicator(Modifier.size(15.dp), palette.accent, 2.dp); true -> Icon(Icons.check, t("سەرکەوت", "Passed"), Modifier.size(17.dp), tint = palette.accent); false -> Icon(Icons.close, t("شکستی هێنا", "Failed"), Modifier.size(17.dp), tint = palette.error) }
                    Text(c.name + if (c.step.isEmpty()) "" else ": ${c.step}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.said, maxLines = 2, overflow = TextOverflow.Ellipsis)
                } }
                if (s.checks?.isEmpty() == true) Small(t("هێشتا هیچ پشکنینێک نییە.", "There are no checks yet."))
                if (s.closed.isNotEmpty()) Small(t("پەیوەندییەکەت مۆڵەتی بینینی ئەمانەی نییە: ", "Your connection may not read: ") + s.closed.joinToString())
                f?.let { Small(it.say(l), color = if (it.how == null || it.how == Follow.How.GREEN) palette.accent else palette.muted) }
                FlowRowOf {
                    if (following) OutlinedButton({ desk.unfollow(talk.id) }, shape = RoundedCornerShape(14.dp)) { Text(t("وەستانی بەدواداچوون", "Stop following")) }
                    else if (s.pull?.open != false && !s.behind) {
                        if (!s.green && !desk.local && desk.ready && !working) Button({ desk.follow(talk); onClose() }, shape = RoundedCornerShape(14.dp), enabled = s.pending.isEmpty()) { Text(t("تا سەوز دەبێت بەدوایدا بچۆ", "Follow until green")) }
                        if (s.red && !desk.local && desk.ready && !working) OutlinedButton({ desk.send(repairWords(l), emptyList(), emptyList(), Mode.AGENT, flow = null, skill = null); onClose() }, shape = RoundedCornerShape(14.dp)) { Text(t("چاکی بکە", "Repair")) }
                        if (!desk.local && desk.ready && !working) OutlinedButton({ desk.send(l.of("تێبینییەکانی سەر داواکاری تێکەڵکردنەکە بخوێنەوە، ئەوانەی ڕاستن جێبەجێیان بکە، و بۆ ئەوانی تر بڵێ بۆچی نا.", "Read the comments on the pull request. Carry out those that are right, and say why not for the others."), emptyList(), emptyList(), Mode.AGENT, flow = null, skill = null); onClose() }, shape = RoundedCornerShape(14.dp)) { Text(t("تێبینییەکان جێبەجێ بکە", "Act on comments")) }
                    }
                    if (s.work.url.startsWith("https://")) OutlinedButton({ runCatching { links.openUri(s.work.url) } }, shape = RoundedCornerShape(14.dp)) { Text(t("لە GitHub بیبینە", "See it on GitHub")) }
                }
                if (!following && !s.green) Small(t("بەدواداچوون: چاوەڕێی پشکنینەکان دەکات، ئەگەر شکستیان هێنا چاکیان دەکات و دەینێرێتە هەمان لق. زۆرترین سێ جار و ٤٠ خولەک. تێکەڵ ناکات.", "Following waits for the checks and, when one fails, repairs it and sends the repair to the same branch: at most three times, for 40 minutes. It does not merge."))
            } }

            if (s.behind) Card { Column(Modifier.padding(14.dp), Arrangement.spacedBy(8.dp)) {
                Text(t("لقەکە لە GitHub گۆڕانکاری نوێی تێدایە کە ئەم چاتە نایزانێت.", "The branch has new commits on GitHub that this chat does not know."), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton({ run { clash = desk.pull(talk, null) } }, shape = RoundedCornerShape(14.dp), enabled = !busy && !working) { Text(t("بیانهێنە", "Take them in")) }
            } }

            if (s.pending.isNotEmpty()) {
                Text(l.of("${l.num(s.pending.size)} فایل دەنێردرێن", if (s.pending.size == 1) "1 file to send" else "${s.pending.size} files to send"), style = MaterialTheme.typography.titleSmall)
                Card { s.pending.take(100).forEach { c ->
                    Row(Modifier.fillMaxWidth().clickable(role = Kind.Button) { look = c }.heightIn(min = 46.dp).padding(horizontal = 14.dp, vertical = 4.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                        Icon(if (c.after == null) Icons.trash else Icons.file, null, Modifier.size(18.dp), tint = palette.muted)
                        Text(c.path, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium.said)
                        Small(if (c.before == null) t("نوێ", "New") else if (c.after == null) t("سڕایەوە", "Deleted") else t("گۆڕدرا", "Changed"))
                    }
                } }
                if (s.pending.any { guarded(it.path) }) Row(Modifier.fillMaxWidth().background(palette.errorSoft, RoundedCornerShape(14.dp)).padding(12.dp), Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.warn, null, Modifier.size(20.dp), tint = palette.error)
                    Small(t("ئاگاداربە: لەناو ئەمانەدا فایلی هەیە کە دیاری دەکات GitHub خۆی چی جێبەجێ بکات. پێش ناردن بیخوێنەوە. تۆکنەکە مۆڵەتی «Workflows»یشی دەوێت.", "Careful: some of these decide what GitHub itself runs. Read them before you send. The token also needs the \"Workflows\" permission."), color = palette.ink)
                }
                OutlinedTextField(title, { title = it.replace('\n', ' ').take(100) }, Modifier.fillMaxWidth(), label = { Text(t("ناونیشان", "Title")) }, singleLine = true, textStyle = LocalTextStyle.current.said, shape = RoundedCornerShape(14.dp))
                if (s.work.pull == 0) OutlinedTextField(body, { body = it.take(4000) }, Modifier.fillMaxWidth(), label = { Text(t("ڕوونکردنەوە", "Description")) }, minLines = 3, maxLines = 8, textStyle = LocalTextStyle.current.said, shape = RoundedCornerShape(14.dp))
            }
            if (s.pending.isNotEmpty() || s.work.head.isNotEmpty() && s.work.pull == 0) {
                if (!repo.push) Small(t("مۆڵەتی نووسینت لەم ڕیپۆیەدا نییە.", "You may not write to this repository."), color = palette.error)
                if (working) Small(t("کاتێک ئەلفا لە کارەکە بووەوە دەتوانیت بینێریت.", "You can send when Alfa has finished."))
                Big(if (s.work.pull > 0) t("بیخە سەر داواکارییەکە", "Add to the pull request") else t("داواکاری تێکەڵکردن بکەرەوە", "Open a draft pull request"), title.isNotBlank() && repo.push && !working && !following && !s.behind && desk.account != null, busy) { run { desk.deliver(talk, title.trim(), body.trim()) } }
                Small(t("دەچێتە لقێکی نوێ لە \u2068${repo.name}\u2069. لقی \u2068${s.work.from}\u2069 ناگۆڕێت تا خۆت لە GitHub تێکەڵی نەکەیت.", "It goes to a separate branch in \u2068${repo.name}\u2069. \u2068${s.work.from}\u2069 does not change until you merge on GitHub."))
            } else if (s.work.pull == 0) Small(t("هیچ گۆڕانکارییەک نییە بۆ ناردن.", "There are no changes to send."))
        }
    }
    look?.let { c -> FileView(c.path, c.after ?: c.before.orEmpty(), if (c.before != null && c.after != null) c.before else null) { look = null } }
    if (clash.isNotEmpty()) AlertDialog({ clash = emptyList() }, title = { Text(t("هەردوولا گۆڕیویانە", "Changed on both sides")) }, text = { Text(t("ئەم فایلانە هەم لێرە و هەم لە GitHub گۆڕدراون:\n", "These files were changed here and on GitHub:\n") + clash.take(20).joinToString("\n") { "\u2068$it\u2069" }) },
        confirmButton = { TextButton({ clash = emptyList(); run { desk.pull(talk, true) } }) { Text(t("هی ئێرە بهێڵەوە", "Keep mine")) } },
        dismissButton = { TextButton({ clash = emptyList(); run { desk.pull(talk, false) } }) { Text(t("هی GitHub وەربگرە", "Take GitHub's")) } })
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlowRowOf(content: @Composable () -> Unit) = FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }

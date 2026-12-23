package rs.skrivan.autoeq.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import rs.skrivan.autoeq.R
import rs.skrivan.autoeq.ui.components.PrimaryButton
import rs.skrivan.autoeq.ui.theme.Palette

private class Page(val icon: ImageVector, val title: Int, val text: Int)

private val pages = listOf(
    Page(Icons.Rounded.GraphicEq, R.string.intro_1_title, R.string.intro_1_text),
    Page(Icons.Rounded.Mic, R.string.intro_2_title, R.string.intro_2_text),
    Page(Icons.Rounded.AutoFixHigh, R.string.intro_3_title, R.string.intro_3_text),
)

/** Uvod pri prvom pokretanju: šta aplikacija radi, kako se meri, tri koraka. */
@Composable
fun Onboarding(onDone: () -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.size - 1
    Box(Modifier.fillMaxSize().background(Palette.Bg), contentAlignment = Alignment.TopCenter) {
    Column(
        Modifier.widthIn(max = 640.dp).fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
            if (!last) TextButton(onDone) { Text(stringResource(R.string.intro_skip), color = Palette.TextDim) }
            else Spacer(Modifier.height(48.dp))
        }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            val p = pages[i]
            Column(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier.size(112.dp).clip(RoundedCornerShape(34.dp)).background(Palette.TealDeep),
                    contentAlignment = Alignment.Center,
                ) { Icon(p.icon, null, Modifier.size(56.dp), tint = Palette.Teal) }
                Spacer(Modifier.height(32.dp))
                Text(stringResource(p.title), style = MaterialTheme.typography.headlineMedium, color = Palette.Text, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(stringResource(p.text), style = MaterialTheme.typography.bodyLarge, color = Palette.TextDim, textAlign = TextAlign.Center)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 20.dp), horizontalArrangement = Arrangement.Center) {
            pages.indices.forEach { i ->
                val sel = i == pager.currentPage
                val w by animateDpAsState(if (sel) 22.dp else 8.dp, label = "dot")
                val c by animateColorAsState(if (sel) Palette.Teal else Palette.Outline, label = "dotc")
                Box(Modifier.padding(horizontal = 4.dp).height(8.dp).width(w).clip(CircleShape).background(c))
            }
        }
        PrimaryButton(
            stringResource(if (last) R.string.intro_start else R.string.intro_next),
            { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
        )
    }
    }
}

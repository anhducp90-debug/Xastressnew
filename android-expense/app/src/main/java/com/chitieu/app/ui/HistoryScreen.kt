package com.chitieu.app.ui

import com.chitieu.app.data.wallets
import com.chitieu.app.t
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.chitieu.app.data.Period
import com.chitieu.app.data.Repository
import com.chitieu.app.data.Transaction

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(repo: Repository, onBack: () -> Unit, onOpen: (Long) -> Unit) {
    var periods by remember { mutableStateOf<List<Period>?>(null) }
    var wallets by remember { mutableStateOf<Map<Long, com.chitieu.app.data.Wallet>>(emptyMap()) }
    var filter by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(Unit) {
        wallets = repo.wallets(includeArchived = true).associateBy { it.id }
        periods = repo.closedPeriods()
    }

    Scaffold(
        containerColor = Wimm.colors.ivory,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Wimm.colors.ivory),
                title = { Text(t("Lịch sử quyết toán")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) }
                },
            )
        },
    ) { padding ->
        val all = periods ?: return@Scaffold
        val used = all.map { it.walletId }.distinct().mapNotNull { wallets[it] }
        val list = all.filter { filter == null || it.walletId == filter }
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp)) {
            if (used.size > 1) item {
                // lọc lịch sử theo ví
                WalletPicker(used, filter ?: -1L, { filter = if (filter == it) null else it }, Modifier.padding(bottom = 12.dp))
            }
            if (list.isEmpty()) {
                item {
                    Text(
                        t("Chưa có kỳ nào được quyết toán."),
                        textAlign = TextAlign.Center,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            items(list, key = { it.id }) { p ->
                PremiumCard(Modifier.fillMaxWidth().padding(bottom = 12.dp), onClick = { onOpen(p.id) }) {
                    PeriodSummary(p, Modifier.padding(18.dp), if (wallets.size > 1) wallets[p.walletId] else null)
                }
            }
        }
    }
}

@Composable
private fun PeriodSummary(p: Period, modifier: Modifier = Modifier, wallet: com.chitieu.app.data.Wallet? = null) {
    Column(modifier) {
        if (wallet != null) { WalletTag(wallet); Spacer(Modifier.height(4.dp)) }
        Text(
            "${date(p.startAt)} – ${p.endAt?.let(::date) ?: "nay"}",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        if (p.carryIn != 0L) {
            SummaryLine(if (p.carryIn < 0) t("Nợ kỳ trước") else t("Dư kỳ trước"), signedMoney(p.carryIn))
        }
        SummaryLine(t("Tổng thu"), money(p.totalIncome), IncomeColor)
        SummaryLine(t("Tổng chi"), money(p.totalExpense), ExpenseColor)
        val adjust = p.balance - p.carryIn - p.totalIncome + p.totalExpense
        if (adjust != 0L) SummaryLine(t("Chuyển ví & số dư đầu"), signedMoney(adjust))
        SummaryLine(
            t("Còn lại"),
            money(p.balance),
            if (p.balance < 0) ExpenseColor else IncomeColor,
            bold = true,
        )
        Text(
            when {
                p.balance == 0L -> t("Kết thúc với số dư {0}", money(0))
                p.carriedOver && p.balance < 0 -> t("Đã ghi nợ sang kỳ sau")
                p.carriedOver -> t("Đã chuyển số dư sang kỳ sau")
                else -> t("Không chuyển sang kỳ sau")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodDetailScreen(repo: Repository, periodId: Long, onBack: () -> Unit, onImage: (String) -> Unit) {
    var period by remember { mutableStateOf<Period?>(null) }
    var txs by remember { mutableStateOf<List<Transaction>>(emptyList()) }
    LaunchedEffect(periodId) {
        period = repo.period(periodId)
        txs = repo.transactions(periodId)
    }
    Scaffold(
        containerColor = Wimm.colors.ivory,
        topBar = {
            TopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(containerColor = Wimm.colors.ivory),
                title = { Text(t("Chi tiết kỳ")) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Quay lại")) }
                },
            )
        },
    ) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding)) {
            period?.let { p ->
                item {
                    PremiumCard(Modifier.fillMaxWidth().padding(16.dp)) { PeriodSummary(p, Modifier.padding(18.dp)) }
                }
            }
            items(txs, key = { it.id }) { tx ->
                TxRow(tx, onClick = { tx.imagePath?.let(onImage) }, onImageClick = onImage)
                HorizontalDivider(Modifier.padding(start = 68.dp))
            }
        }
    }
}

/** Xem ảnh toàn màn hình, chụm 2 ngón để phóng to, chạm đúp để về mặc định. */
@Composable
fun ImageViewerScreen(path: String, onBack: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 6f)
        offset = if (scale == 1f) Offset.Zero else offset + pan
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { scale = 1f; offset = Offset.Zero })
            }
            .transformable(state),
    ) {
        LocalImage(
            path,
            Modifier
                .fillMaxSize()
                .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
            reqSize = 2000,
            contentScale = ContentScale.Fit,
        )
        IconButton(onClick = onBack, modifier = Modifier.align(Alignment.TopStart).statusBarsPadding().padding(8.dp)) {
            Icon(Icons.Default.Close, contentDescription = t("Đóng"), tint = Color.White)
        }
    }
}

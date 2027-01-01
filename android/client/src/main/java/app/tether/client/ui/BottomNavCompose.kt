package app.tether.client.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.tether.client.R
import com.itos.coui.shape.CouiShape

internal data class NavTabItem(
    val iconRes: Int,
    val label: String,
    val badgeCount: Int = 0,
    val contentDescription: String,
)

private val FloatingNavShape = CouiShape(28.dp)
private val NavTabPillShape = CouiShape(24.dp)

@Composable
internal fun TetherBottomNavBar(
    tabs: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val floatingBg = colorResource(R.color.nav_floating_bg)
    val borderStroke = colorResource(R.color.card_stroke)
    val activePill = colorResource(R.color.nav_active_pill)
    val selectedTint = colorResource(R.color.nav_selected_tint)
    val unselectedTint = colorResource(R.color.nav_unselected_tint)
    val badgeBg = colorResource(R.color.bad)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(FloatingNavShape)
                .background(floatingBg)
                .border(1.dp, borderStroke, FloatingNavShape)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            tabs.forEachIndexed { index, item ->
                val isSelected = index == selectedIndex
                val tint = if (isSelected) selectedTint else unselectedTint
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(NavTabPillShape)
                        .background(if (isSelected) activePill else Color.Transparent)
                        .semantics {
                            contentDescription = item.contentDescription
                            selected = isSelected
                            role = Role.Tab
                        }
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Image(
                                painter = painterResource(item.iconRes),
                                contentDescription = null,
                                colorFilter = ColorFilter.tint(tint),
                                modifier = Modifier.size(22.dp),
                            )
                            if (item.badgeCount > 0) {
                                val badgeText = if (item.badgeCount > 99) "99+" else item.badgeCount.toString()
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 9.dp, y = (-4).dp)
                                        .height(16.dp)
                                        .widthIn(min = 16.dp)
                                        .clip(CircleShape)
                                        .background(badgeBg)
                                        .padding(horizontal = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    CouiText(
                                        text = badgeText,
                                        size = 10f,
                                        color = Color.White,
                                        medium = true,
                                        tabular = true,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        CouiText(
                            text = item.label,
                            size = 11f,
                            color = tint,
                            medium = isSelected,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

internal fun Context.createBottomNavComposeView(
    tabs: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
): ComposeView = couiComposeView {
    TetherBottomNavBar(
        tabs = tabs,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
    )
}

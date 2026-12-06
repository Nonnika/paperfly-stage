package cn.paperfly.workbench.home.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.paperfly.workbench.R
import cn.paperfly.workbench.ui.FlatTheme

@Composable
internal fun EmptySetCopy() {
    val c = FlatTheme.colors
    Column {
        Text(
            text = stringResource(R.string.home_sets_empty),
            color = c.ink,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = stringResource(R.string.home_sets_detail),
            color = c.inkMuted,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        )
    }
}

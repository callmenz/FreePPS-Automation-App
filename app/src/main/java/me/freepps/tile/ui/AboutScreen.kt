package me.freepps.tile.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import me.freepps.tile.R
import me.freepps.tile.ui.component.LineGlyph
import me.freepps.tile.ui.component.LineGlyphIcon
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.PlainCard
import me.freepps.tile.ui.component.SectionTitle
import me.freepps.tile.ui.theme.LocalFreePPSColors
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Scaffold

private const val PROFILE_URL = "https://github.com/callmenz"
private const val APP_REPOSITORY = "https://github.com/callmenz/FreePPS-Automation-App"
private const val MODULE_REPOSITORY = "https://github.com/callmenz/FreePPS-Automation"
private const val UPSTREAM_AUTHOR_URL = "https://github.com/Seyud"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val colors = LocalFreePPSColors.current
    val versionName = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull().orEmpty()
    }
    val openUrl = { url: String ->
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    // 处理返回按键
    BackHandler {
        onBack()
    }

    Scaffold(
        topBar = {
            PageTopBar(
                title = stringResource(R.string.about),
                titleSize = 20.sp,
                onBack = onBack,
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部应用标识行
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_launcher_about),
                        contentDescription = stringResource(R.string.app_name),
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp)),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "FreePPS",
                            fontSize = 21.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.textPrimary,
                        )
                        Text(
                            text = stringResource(
                                R.string.about_version_format,
                                versionName.ifBlank { "—" },
                            ),
                            modifier = Modifier.padding(top = 2.dp),
                            fontSize = 12.sp,
                            color = colors.textSecondary,
                        )
                    }
                }
            }

            item { SectionTitle(stringResource(R.string.about_me)) }

            item {
                PlainCard {
                    BasicComponent(
                        title = "callmenz",
                        summary = stringResource(R.string.about_maintainer_summary, "@callmenz"),
                        startAction = {
                            Image(
                                painter = painterResource(id = R.drawable.callmenz_avatar),
                                contentDescription = stringResource(R.string.about_maintainer_avatar_desc),
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(42.dp)
                                    .clip(CircleShape),
                            )
                        },
                        endActions = { TrailingChevron() },
                        onClick = { openUrl(PROFILE_URL) },
                    )
                }
            }

            item { SectionTitle(stringResource(R.string.source_code)) }

            item {
                PlainCard {
                    BasicComponent(
                        title = stringResource(R.string.about_modified_project),
                        summary = "callmenz/FreePPS-Automation-App",
                        endActions = { TrailingChevron() },
                        onClick = { openUrl(APP_REPOSITORY) },
                    )
                    BasicComponent(
                        title = stringResource(R.string.about_companion_module),
                        summary = "callmenz/FreePPS-Automation",
                        endActions = { TrailingChevron() },
                        onClick = { openUrl(MODULE_REPOSITORY) },
                    )
                }
            }

            item { SectionTitle(stringResource(R.string.about_upstream_author)) }

            item {
                PlainCard {
                    BasicComponent(
                        title = "Seyud",
                        summary = stringResource(R.string.about_original_author_summary, "@Seyud"),
                        startAction = {
                            Image(
                                painter = painterResource(id = R.drawable.author_avatar),
                                contentDescription = stringResource(R.string.author_avatar_desc),
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(40.dp)
                                    .clip(CircleShape),
                            )
                        },
                        endActions = { TrailingChevron() },
                        onClick = { openUrl(UPSTREAM_AUTHOR_URL) },
                    )
                }
            }

            item { SectionTitle(stringResource(R.string.open_source_license)) }

            item {
                PlainCard {
                    LicenseRow(
                        title = stringResource(R.string.about_app_license),
                        license = "Apache-2.0",
                        onClick = { openUrl("$APP_REPOSITORY/blob/HEAD/LICENSE") },
                    )
                    LicenseRow(
                        title = stringResource(R.string.about_module_license),
                        license = "GPL-3.0",
                        onClick = { openUrl("$MODULE_REPOSITORY/blob/HEAD/LICENSE") },
                    )
                }
            }

            item {
                Text(
                    text = stringResource(R.string.about_local_only),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    fontSize = 11.sp,
                    color = colors.textTertiary,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun TrailingChevron() {
    val colors = LocalFreePPSColors.current
    LineGlyphIcon(
        glyph = LineGlyph.ChevronRight,
        tint = colors.textTertiary,
        iconSize = 16.dp,
        strokeWidth = 1.6.dp,
    )
}

@Composable
private fun LicenseRow(
    title: String,
    license: String,
    onClick: () -> Unit,
) {
    val colors = LocalFreePPSColors.current
    BasicComponent(
        title = title,
        endActions = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = license,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                )
                Spacer(modifier = Modifier.width(4.dp))
                TrailingChevron()
            }
        },
        onClick = onClick,
    )
}

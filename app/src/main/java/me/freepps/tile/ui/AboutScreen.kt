package me.freepps.tile.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import me.freepps.tile.R
import me.freepps.tile.ui.component.PageTopBar
import me.freepps.tile.ui.component.SectionTitle
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Scaffold

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    // 处理返回按键
    BackHandler {
        onBack()
    }

    Scaffold(
        topBar = {
            PageTopBar(
                title = stringResource(R.string.about),
                onBack = onBack,
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 12.dp,
                bottom = padding.calculateBottomPadding() + 12.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionTitle(
                    text = stringResource(R.string.author),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = "Seyud",
                        summary = "@Seyud",
                        startAction = {
                            Image(
                                painter = painterResource(id = R.drawable.author_avatar),
                                contentDescription = stringResource(R.string.author_avatar_desc),
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(40.dp)
                                    .clip(CircleShape)
                            )
                        },
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Seyud")
                            )
                            context.startActivity(intent)
                        }
                    )
                }
            }

            item {
                SectionTitle(
                    text = stringResource(R.string.project_info),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = stringResource(R.string.source_code),
                        summary = "https://github.com/Seyud/FreePPS",
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Seyud/FreePPS")
                            )
                            context.startActivity(intent)
                        }
                    )
                }
            }

            item {
                SectionTitle(
                    text = stringResource(R.string.open_source_license),
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
            }

            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    BasicComponent(
                        title = stringResource(R.string.license),
                        summary = stringResource(R.string.view_license),
                        onClick = {
                            val intent = Intent(
                                Intent.ACTION_VIEW,
                                Uri.parse("https://github.com/Seyud/FreePPS/blob/main/LICENSE")
                            )
                            context.startActivity(intent)
                        }
                    )
                }
            }
        }
    }
}

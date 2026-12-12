package com.fgym.ui.exercises

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fgym.ui.components.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import com.fgym.ui.components.AppDialog
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.fgym.ui.components.EmptyState
import com.fgym.ui.components.SectionHeader
import com.fgym.ui.rememberAppContainer
import com.fgym.ui.components.ActionText
import androidx.compose.foundation.shape.RoundedCornerShape
import com.fgym.ui.components.pressScale
import com.fgym.ui.components.FilterChip
import com.fgym.ui.components.AddExerciseDialog

@Composable
fun ExercisesScreen(onOpenExercise: (Long) -> Unit) {
    val container = rememberAppContainer()
    val vm: ExercisesViewModel = viewModel(factory = ExercisesViewModel.factory(container))
    val exercises by vm.exercises.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    val keyword by vm.keyword.collectAsStateWithLifecycle()
    val category by vm.selectedCategory.collectAsStateWithLifecycle()
    val equipment by vm.selectedEquipment.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val equipments by vm.equipments.collectAsStateWithLifecycle()
    val totalCount by vm.totalCount.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsStateWithLifecycle()

    Scaffold(
        topBar = {
            SmallTopAppBar(
                title = "动作库",
                actions = {
                    IconButton(onClick = { showAdd = true }) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "添加自定义动作",
                            tint = MiuixTheme.colorScheme.primary,
                        )
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.padding(padding)) {
            // 搜索框：凹槽底交给 Miuix 自己的容器画。
            // 原来外面又套了一层「胶囊裁切 + 主色描边」，但 Miuix TextField 内部
            // 固定按 16dp 圆角画自己的底和边——外壳是 28dp 的胶囊，内层那四个角
            // 全被外壳的圆弧切掉，看着像边框断了。外部装饰一律不加。
            TextField(
                value = keyword,
                onValueChange = { vm.setKeyword(it) },
                label = "搜索动作名称或部位",
                singleLine = true,
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null)
                },
                colors = top.yukonga.miuix.kmp.basic.TextFieldDefaults.textFieldColors(
                    // 和页面底色只差 5 级，压一层「凹槽」才分得清哪里能点
                    backgroundColor = MiuixTheme.colorScheme.surfaceContainerHighest,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            // 分类筛选
            LazyRow(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    FilterChip(
                        label = "全部",
                        selected = category == null,
                        onClick = { vm.setCategory(null) },
                    )
                }
                items(categories) { cat ->
                    FilterChip(
                        label = cat,
                        selected = category == cat,
                        onClick = { vm.setCategory(cat) },
                    )
                }
            }

            // 器械筛选（按数据库中实际存在的器械动态生成）
            if (equipments.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        FilterChip(
                            label = "全部器械",
                            selected = equipment == null,
                            onClick = { vm.setEquipment(null) },
                        )
                    }
                    items(equipments) { eq ->
                        FilterChip(
                            label = eq,
                            selected = equipment == eq,
                            onClick = { vm.setEquipment(eq) },
                        )
                    }
                }
            }

            // 库里有几条必须能直接看到：动作库是按名字差集增量补齐的，
            // 某次补齐没跑成时列表会静静停在旧条数，靠手滑是感觉不出来的
            val filtering = category != null || equipment != null || keyword.isNotBlank()
            Row(
                // 左右和卡片用同一条 16dp 栅格：以前写 20dp，标题比下面的卡片往里缩 4dp
                modifier = Modifier.padding(
                    start = com.fgym.ui.theme.Spacing.Gutter,
                    top = 10.dp,
                    end = com.fgym.ui.theme.Spacing.Gutter,
                ),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (filtering) {
                        "筛选出 ${exercises.size} 个 · 全部 $totalCount"
                    } else {
                        "共 $totalCount 个动作"
                    },
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                // 排序：分类顺序是稳定基准，常练 / 最近 来自真实训练数据。
                // 三个两字药丸并排，比一个下拉菜单少一次点击、也不遮列表。
                com.fgym.data.prefs.ExerciseSort.entries.forEach { mode ->
                    if (mode != com.fgym.data.prefs.ExerciseSort.entries.first()) {
                        Spacer(Modifier.width(6.dp))
                    }
                    SortChip(
                        label = mode.label,
                        selected = sort == mode,
                        onClick = { vm.setSort(mode) },
                    )
                }
            }

            if (exercises.isEmpty()) {
                EmptyState(text = "没有找到相关动作\n试试其他关键词或分类")
            } else {
                LazyColumn(
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        top = 6.dp,
                        bottom = com.fgym.ui.LocalBottomBarSpace.current
                    )
                ) {
                    items(exercises, key = { it.id }) { exercise ->
                        Card(
                            modifier = Modifier
                                // 搜索 / 切分类时留下的卡片滑到新位置，筛掉的淡出
                                .animateItem()
                                .fillMaxWidth()
                                // 按下时轻微缩小，给一个「确实按到了」的实感
                                .pressScale()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            onClick = { onOpenExercise(exercise.id) },
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(exercise.name, style = MiuixTheme.textStyles.main)
                                    Text(
                                        text = "${exercise.category} · ${exercise.equipment}" +
                                            if (exercise.primaryMuscle.isNotEmpty()) " · ${exercise.primaryMuscle}" else "",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                if (exercise.isCustom) {
                                    Text(
                                        text = "自定义",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        AddExerciseDialog(
            onDismiss = { showAdd = false },
            onConfirm = { name, cat, equip, muscle, secondary ->
                vm.addExercise(name, cat, equip, muscle, secondary)
                showAdd = false
            },
        )
    }
}

/** 排序药丸。两字标签，选中用主色实底，未选中只是描边，视觉上不抢列表。 */
@Composable
private fun SortChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(com.fgym.ui.theme.Radius.Small)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(
                // 和分类筛选条同一套选中语言：主色淡底 + 主色字，不做实心色块
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                else androidx.compose.ui.graphics.Color.Transparent
            )
            .then(
                if (selected) Modifier
                else Modifier.border(
                    1.dp,
                    MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f),
                    shape,
                )
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = if (selected) MiuixTheme.colorScheme.primary
            else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

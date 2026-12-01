// 문서 텍스트 검색 막대: 검색어 입력, 결과 수(현재/전체), 이전·다음 결과, 닫기
package io.github.binseo771117.nanumpdf.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchTopBar(
    search: SearchState?,
    onSearch: (String) -> Unit,
    onMove: (Int) -> Unit,
    onClose: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(search?.query.orEmpty()) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val hasHits = !search?.hits.isNullOrEmpty()

    TopAppBar(
        title = {
            TextField(
                value = text,
                onValueChange = { text = it },
                placeholder = { Text("문서에서 찾기") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch(text) }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                ),
                modifier = Modifier.focusRequester(focus),
            )
        },
        navigationIcon = {
            IconButton(onClick = onClose) { Icon(Icons.Filled.Close, contentDescription = "검색 닫기") }
        },
        actions = {
            when {
                search?.running == true -> CircularProgressIndicator(Modifier.padding(horizontal = 12.dp).size(20.dp), strokeWidth = 2.dp)
                search != null && search.query.isNotEmpty() -> Text(
                    if (hasHits) "${search.current + 1}/${search.hits.size}" else "0",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
            IconButton(onClick = { onMove(-1) }, enabled = hasHits) {
                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "이전 결과")
            }
            IconButton(onClick = { onMove(1) }, enabled = hasHits) {
                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "다음 결과")
            }
        },
    )
}

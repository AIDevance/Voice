package voice.features.reader

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import voice.ebook.Section

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SectionSheet(
  sections: List<Section>,
  current: Int,
  choose: (Int) -> Unit,
  dismiss: () -> Unit,
) {
  ModalBottomSheet(
    onDismissRequest = dismiss,
    sheetState =
      rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded),
      ),
  ) {
    Text(
      stringResource(R.string.reader_sections),
      Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
      style = MaterialTheme.typography.headlineSmall,
    )
    LazyColumn(
      state = rememberLazyListState((current - 1).coerceAtLeast(0)),
      contentPadding = PaddingValues(bottom = 24.dp),
    ) {
      itemsIndexed(sections) { index, section ->
        val selected = index == current
        Text(
          section.title ?: (index + 1).toString(),
          Modifier.fillMaxWidth()
            .selectable(selected) { choose(index) }
            .padding(vertical = 14.dp)
            .padding(start = (24 + 16 * section.level.coerceAtMost(4)).dp, end = 24.dp),
          style = MaterialTheme.typography.bodyLarge,
          color =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

package com.invisible.app.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.invisible.app.ui.theme.*
import com.invisible.app.viewmodel.CellularViewModel

@Composable
fun CellularScreen() {
    val viewModel: CellularViewModel = viewModel()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
    ) {
        Text(text = "Сотовая вышка", style = DisplayStyle)

        Text(text = "Оператор: ${viewModel.getOperatorName()}", style = TitleStyle)

        Text(text = "Информация о базовой станции:", style = CaptionStyle, color = TextSecondary)
        Text(text = "Cell ID, LAC/TAC, PCI, dBm, ASU — загрузка...", style = CaptionStyle, color = TextSecondary)
    }
}

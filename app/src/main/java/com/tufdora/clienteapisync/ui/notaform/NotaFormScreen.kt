package com.tufdora.clienteapisync.ui.notaform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.ui.theme.ClienteApiSyncTheme

@Composable
fun NotaFormRoute(
    onDone: () -> Unit,
    viewModel: NotaFormViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.saved) {
        if (state.saved) onDone()
    }

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    NotaFormScreen(
        state = state,
        onPacienteChange = viewModel::onPacienteChange,
        onContenidoChange = viewModel::onContenidoChange,
        onFechaChange = viewModel::onFechaChange,
        onEstadoChange = viewModel::onEstadoChange,
        onSave = viewModel::save,
        onBack = onDone,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotaFormScreen(
    state: NotaFormUiState,
    onPacienteChange: (String) -> Unit,
    onContenidoChange: (String) -> Unit,
    onFechaChange: (String) -> Unit,
    onEstadoChange: (EstadoNota) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text(if (state.isEditing) "Editar nota" else "Nueva nota") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = state.paciente,
                onValueChange = onPacienteChange,
                label = { Text("Paciente") },
                singleLine = true,
                enabled = !state.isSaving,
                isError = state.pacienteError != null,
                supportingText = state.pacienteError?.let { error ->
                    { Text(error) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.fechaAtencion,
                onValueChange = onFechaChange,
                label = { Text("Fecha de atención") },
                placeholder = { Text("AAAA-MM-DD") },
                singleLine = true,
                enabled = !state.isSaving,
                isError = state.fechaError != null,
                supportingText = state.fechaError?.let { error ->
                    { Text(error) }
                },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Next,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            OutlinedTextField(
                value = state.contenido,
                onValueChange = onContenidoChange,
                label = { Text("Contenido") },
                enabled = !state.isSaving,
                isError = state.contenidoError != null,
                supportingText = state.contenidoError?.let { error ->
                    { Text(error) }
                },
                minLines = 6,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Default,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 160.dp),
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Estado",
                    style = MaterialTheme.typography.labelLarge,
                )
                EstadoNota.entries.forEach { estado ->
                    FilterChip(
                        selected = state.estado == estado,
                        onClick = { onEstadoChange(estado) },
                        enabled = !state.isSaving,
                        label = { Text(estado.name) },
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onSave,
                enabled = state.canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
            ) {
                if (state.isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Text("Guardar")
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NotaFormScreenCreatePreview() {
    ClienteApiSyncTheme {
        NotaFormScreen(
            state = NotaFormUiState(
                paciente = "Rocco",
                contenido = "Control post quirúrgico. Herida limpia, sin secreción.",
                fechaAtencion = "2026-02-03",
                estado = EstadoNota.ABIERTA,
                canSave = true,
            ),
            onPacienteChange = {},
            onContenidoChange = {},
            onFechaChange = {},
            onEstadoChange = {},
            onSave = {},
            onBack = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NotaFormScreenEditErrorsPreview() {
    ClienteApiSyncTheme {
        NotaFormScreen(
            state = NotaFormUiState(
                notaId = "nota-1",
                paciente = "",
                contenido = "",
                fechaAtencion = "03/02/2026",
                estado = EstadoNota.CERRADA,
                isEditing = true,
                pacienteError = "Ingresá el paciente",
                contenidoError = "Ingresá el contenido de la atención",
                fechaError = "Usá el formato AAAA-MM-DD",
                canSave = false,
            ),
            onPacienteChange = {},
            onContenidoChange = {},
            onFechaChange = {},
            onEstadoChange = {},
            onSave = {},
            onBack = {},
        )
    }
}

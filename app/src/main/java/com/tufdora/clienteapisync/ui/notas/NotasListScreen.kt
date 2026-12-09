package com.tufdora.clienteapisync.ui.notas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.tufdora.clienteapisync.model.EstadoNota
import com.tufdora.clienteapisync.model.Nota
import com.tufdora.clienteapisync.model.SyncStatus
import com.tufdora.clienteapisync.ui.theme.ClienteApiSyncTheme

@Composable
fun NotasListRoute(
    username: String,
    onCreateNota: () -> Unit,
    onEditNota: (String) -> Unit,
    viewModel: NotasListViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    NotasListScreen(
        state = state,
        username = username,
        onRefresh = viewModel::refresh,
        onVerifySession = viewModel::verifySession,
        onLogout = viewModel::logout,
        onCreateNota = onCreateNota,
        onEditNota = onEditNota,
        onRetry = viewModel::retryFailed,
        snackbarHostState = snackbarHostState,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotasListScreen(
    state: NotasListUiState,
    username: String,
    onRefresh: () -> Unit,
    onVerifySession: () -> Unit,
    onLogout: () -> Unit,
    onCreateNota: () -> Unit,
    onEditNota: (String) -> Unit,
    onRetry: (String) -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "MedVet Notas",
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "$username · ${state.baseUrl}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = onVerifySession,
                        enabled = !state.isSessionBusy,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Verificar sesión",
                        )
                    }
                    IconButton(
                        onClick = onLogout,
                        enabled = !state.isSessionBusy,
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ExitToApp,
                            contentDescription = "Cerrar sesión",
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onCreateNota,
                icon = {
                    Icon(
                        imageVector = Icons.Filled.Add,
                        contentDescription = null,
                    )
                },
                text = { Text("Nueva nota") },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SyncBanner(
                state = state.syncState,
                onRetry = onRefresh,
            )
            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                if (state.notas.isEmpty() && !state.isRefreshing) {
                    EmptyNotas(onRefresh = onRefresh)
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            top = 16.dp,
                            end = 16.dp,
                            bottom = 88.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(
                            items = state.notas,
                            key = { it.id },
                        ) { nota ->
                            NotaCard(
                                nota = nota,
                                onClick = { onEditNota(nota.id) },
                                onRetry = { onRetry(nota.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncBanner(
    state: SyncBannerState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val containerColor = when (state) {
        SyncBannerState.Loading -> MaterialTheme.colorScheme.surfaceVariant
        is SyncBannerState.Synced -> MaterialTheme.colorScheme.secondaryContainer
        SyncBannerState.OfflineCached -> MaterialTheme.colorScheme.tertiaryContainer
        is SyncBannerState.Error -> MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = when (state) {
        SyncBannerState.Loading -> MaterialTheme.colorScheme.onSurfaceVariant
        is SyncBannerState.Synced -> MaterialTheme.colorScheme.onSecondaryContainer
        SyncBannerState.OfflineCached -> MaterialTheme.colorScheme.onTertiaryContainer
        is SyncBannerState.Error -> MaterialTheme.colorScheme.onErrorContainer
    }
    val label = when (state) {
        SyncBannerState.Loading -> "Sincronizando..."
        is SyncBannerState.Synced -> state.syncedAtLabel
            ?.let { "Sincronizado · $it" }
            ?: "Sincronizado"

        SyncBannerState.OfflineCached -> "Sin conexión — mostrando caché"
        is SyncBannerState.Error -> state.message
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 44.dp)
                .padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state is SyncBannerState.Loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = contentColor,
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (state is SyncBannerState.OfflineCached || state is SyncBannerState.Error) {
                TextButton(
                    onClick = onRetry,
                    colors = ButtonDefaults.textButtonColors(contentColor = contentColor),
                ) {
                    Text("Reintentar")
                }
            }
        }
    }
}

@Composable
private fun NotaCard(
    nota: Nota,
    onClick: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = nota.paciente,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                EstadoChip(estado = nota.estado)
            }
            Text(
                text = nota.fechaAtencion,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = nota.contenido,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            SyncBadge(
                status = nota.syncStatus,
                lastSyncError = nota.lastSyncError,
            )
            if (nota.syncStatus == SyncStatus.FAILED) {
                TextButton(onClick = onRetry) {
                    Text("Reintentar")
                }
            }
        }
    }
}

@Composable
private fun EstadoChip(
    estado: EstadoNota,
    modifier: Modifier = Modifier,
) {
    val containerColor = when (estado) {
        EstadoNota.ABIERTA -> MaterialTheme.colorScheme.primaryContainer
        EstadoNota.CERRADA -> MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = when (estado) {
        EstadoNota.ABIERTA -> MaterialTheme.colorScheme.onPrimaryContainer
        EstadoNota.CERRADA -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        color = containerColor,
        contentColor = contentColor,
        shape = RoundedCornerShape(percent = 50),
        modifier = modifier,
    ) {
        Text(
            text = estado.name,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun SyncBadge(
    status: SyncStatus,
    lastSyncError: String?,
    modifier: Modifier = Modifier,
) {
    val color = when (status) {
        SyncStatus.SYNCED -> MaterialTheme.colorScheme.onSurfaceVariant
        SyncStatus.PENDING -> MaterialTheme.colorScheme.tertiary
        SyncStatus.FAILED -> MaterialTheme.colorScheme.error
    }
    val label = when (status) {
        SyncStatus.SYNCED -> "Sincronizado"
        SyncStatus.PENDING -> "Pendiente de subir"
        SyncStatus.FAILED -> "Error de sync"
    }

    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = color,
        )
        if (status == SyncStatus.FAILED && lastSyncError != null) {
            Text(
                text = lastSyncError,
                style = MaterialTheme.typography.labelSmall,
                color = color,
            )
        }
    }
}

@Composable
private fun EmptyNotas(
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Sin notas todavía",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Actualizá para traer las notas del servidor.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Button(onClick = onRefresh) {
            Text("Actualizar")
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun NotasListScreenPreview() {
    ClienteApiSyncTheme {
        NotasListScreen(
            state = NotasListUiState(
                notas = listOf(
                    Nota(
                        id = "nota-1",
                        paciente = "Rocco",
                        contenido = "Control post quirúrgico. Herida limpia, sin secreción. " +
                            "Se retiran puntos en 7 días y se continúa con analgesia.",
                        fechaAtencion = "2026-02-03",
                        estado = EstadoNota.ABIERTA,
                        syncStatus = SyncStatus.SYNCED,
                        remoteUpdatedAt = "2026-02-03T14:12:00Z",
                        localUpdatedAt = 1_770_120_720_000L,
                    ),
                    Nota(
                        id = "nota-2",
                        paciente = "Michi",
                        contenido = "Vacunación anual completa.",
                        fechaAtencion = "2026-02-04",
                        estado = EstadoNota.CERRADA,
                        syncStatus = SyncStatus.PENDING,
                        remoteUpdatedAt = null,
                        localUpdatedAt = 1_770_207_000_000L,
                        lastSyncError = null,
                    ),
                    Nota(
                        id = "nota-3",
                        paciente = "Toby",
                        contenido = "Revisión de oído derecho.",
                        fechaAtencion = "2026-02-05",
                        estado = EstadoNota.ABIERTA,
                        syncStatus = SyncStatus.FAILED,
                        remoteUpdatedAt = null,
                        localUpdatedAt = 1_770_293_400_000L,
                        lastSyncError = "Sin conexión con el servidor",
                    ),
                ),
                baseUrl = "http://10.0.2.2:8000/",
                syncState = SyncBannerState.OfflineCached,
            ),
            username = "demo",
            onRefresh = {},
            onVerifySession = {},
            onLogout = {},
            onCreateNota = {},
            onEditNota = {},
            onRetry = {},
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun NotasListScreenEmptyPreview() {
    ClienteApiSyncTheme {
        NotasListScreen(
            state = NotasListUiState(
                notas = emptyList(),
                baseUrl = "http://10.0.2.2:8000/",
                syncState = SyncBannerState.Synced(syncedAtLabel = "09:41:12"),
            ),
            username = "demo",
            onRefresh = {},
            onVerifySession = {},
            onLogout = {},
            onCreateNota = {},
            onEditNota = {},
            onRetry = {},
        )
    }
}

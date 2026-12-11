package br.ufv.hashlens.ui.capture

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocationOff
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.LocationSearching
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material.icons.outlined.WrongLocation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.ufv.hashlens.R
import br.ufv.hashlens.ui.common.LocationFormat
import br.ufv.hashlens.ui.theme.HashLensTheme

// Controles sobre o visor da Câmera (CaptureScreen): sempre nas cores da câmera, nos dois temas

private const val DISABLED_ALPHA = 0.38f

/** Indicação discreta de que a foto será registrada, sobre um véu para ler em qualquer fundo. */
@Composable
internal fun RegisterHint() {
    val camera = HashLensTheme.cameraColors
    Row(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(camera.scrim)
            .padding(horizontal = HashLensTheme.spacing.md, vertical = HashLensTheme.spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HashLensTheme.spacing.xs)
    ) {
        Icon(
            Icons.Outlined.Verified,
            contentDescription = null,
            tint = camera.content,
            modifier = Modifier.size(HashLensTheme.sizes.smallIcon)
        )
        Text(
            stringResource(R.string.camera_will_register),
            style = MaterialTheme.typography.labelMedium,
            color = camera.content,
            textAlign = TextAlign.Center
        )
    }
}

/** Espera sobre o visor ou a foto, sempre com texto (direção visual §6). */
@Composable
internal fun ProcessingLabel(text: String = stringResource(R.string.camera_processing)) {
    val camera = HashLensTheme.cameraColors
    Row(
        Modifier
            .clip(MaterialTheme.shapes.medium)
            .background(camera.scrim)
            .padding(HashLensTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(HashLensTheme.spacing.md)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(HashLensTheme.sizes.icon),
            color = camera.content,
            strokeWidth = HashLensTheme.sizes.cornerMarkStroke
        )
        Text(
            text,
            style = MaterialTheme.typography.bodyLarge,
            color = camera.content
        )
    }
}

/**
 * Disparador: anel e disco em Papel, 72 dp, na zona do polegar.
 *
 * @param description o que o leitor de tela diz; bloqueado pela localização, "Aguardando localização".
 */
@Composable
internal fun Shutter(
    enabled: Boolean,
    onClick: () -> Unit,
    description: String = stringResource(R.string.action_take_photo)
) {
    val camera = HashLensTheme.cameraColors
    val color = if (enabled) camera.content else camera.content.copy(alpha = DISABLED_ALPHA)
    Box(
        Modifier
            .size(HashLensTheme.sizes.shutter)
            .clip(CircleShape)
            .border(BorderStroke(HashLensTheme.sizes.cornerMarkStroke * 2, color), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(HashLensTheme.spacing.sm)
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(color)
        )
    }
}

@Composable
internal fun CameraIconButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    val camera = HashLensTheme.cameraColors
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = camera.scrim,
            contentColor = camera.content,
            disabledContainerColor = camera.scrim,
            disabledContentColor = camera.content.copy(alpha = DISABLED_ALPHA)
        )
    ) {
        Icon(icon, contentDescription = description)
    }
}

/**
 * Alternância "Localização" da barra superior (030 contracts/ui-states.md §1). Ligada, o botão se
 * inverte (fundo claro), para o estado não depender só do ícone.
 */
@Composable
internal fun LocationToggle(on: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val camera = HashLensTheme.cameraColors
    val description = stringResource(if (on) R.string.location_toggle_on else R.string.location_toggle_off)
    val container = if (on) camera.content else camera.scrim
    val content = if (on) camera.background else camera.content
    IconButton(
        onClick = onClick,
        enabled = enabled,
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = container.copy(alpha = if (on) DISABLED_ALPHA else container.alpha),
            disabledContentColor = content.copy(alpha = DISABLED_ALPHA)
        ),
        modifier = Modifier.semantics { stateDescription = description }
    ) {
        Icon(
            if (on) Icons.Outlined.LocationOn else Icons.Outlined.LocationOff,
            contentDescription = description
        )
    }
}

/**
 * Faixa sobre o visor, logo acima do disparador: o estado da localização com a opção ligada
 * (030 contracts/ui-states.md §1). Mudanças são anunciadas pelo leitor de tela ("Localização pronta").
 *
 * Sem faixa com a opção desligada e enquanto o pedido de permissão está em curso.
 */
@Composable
internal fun LocationStatusStrip(status: LocationStatus, onCaptureWithoutLocation: () -> Unit) {
    val (icon, text) = when (status) {
        LocationStatus.Off, LocationStatus.NeedsPermission -> return
        LocationStatus.Searching -> Icons.Outlined.LocationSearching to stringResource(R.string.location_searching)
        LocationStatus.ServiceDisabled ->
            Icons.Outlined.LocationOff to stringResource(R.string.location_service_disabled)
        LocationStatus.Untrusted -> Icons.Outlined.WrongLocation to stringResource(R.string.location_untrusted)
        is LocationStatus.Ready -> Icons.Outlined.LocationOn to stringResource(
            if (status.approximate) R.string.location_ready_approximate else R.string.location_ready,
            LocationFormat.accuracy(status.accuracyMeters)
        )
    }
    CameraStrip(
        icon = icon,
        text = text,
        action = stringResource(R.string.action_capture_without_location).takeUnless { status.allowsShutter },
        onAction = onCaptureWithoutLocation
    )
}

/** Faixa com um aviso e uma ação (permissão de localização negada). */
@Composable
internal fun CameraNoticeStrip(text: String, action: String, onAction: () -> Unit) =
    CameraStrip(icon = Icons.Outlined.LocationOff, text = text, action = action, onAction = onAction)

@Composable
private fun CameraStrip(icon: ImageVector, text: String, action: String?, onAction: () -> Unit) {
    val camera = HashLensTheme.cameraColors
    val spacing = HashLensTheme.spacing
    Column(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.medium)
            .background(camera.scrim)
            .padding(
                start = spacing.md,
                end = spacing.md,
                top = spacing.sm,
                bottom = if (action ==
                    null
                ) {
                    spacing.sm
                } else {
                    0.dp
                }
            )
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.sm)
        ) {
            // Decorativo: o texto ao lado diz o estado
            Icon(
                icon,
                contentDescription = null,
                tint = camera.content,
                modifier = Modifier.size(HashLensTheme.sizes.icon)
            )
            Text(text, style = MaterialTheme.typography.bodyMedium, color = camera.content)
        }
        if (action != null) {
            TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) {
                Text(action, style = MaterialTheme.typography.labelLarge, color = camera.content)
            }
        }
    }
}

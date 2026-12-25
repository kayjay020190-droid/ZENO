package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.auth.findActivity
import com.example.billing.BillingState
import com.example.billing.StorePlanInfo
import com.example.ui.theme.ConfirmEmerald
import com.example.ui.theme.IceCyan
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ObsidianSurfaceHigh
import com.example.ui.theme.ObsidianVoid
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

/**
 * Zeno subscription & one-time purchase screen powered by Google Play Billing 7.1.1.
 * Displays real localized Play Store pricing when products are configured in Play Console.
 */
@Composable
fun SubscriptionScreen(
    billingState: BillingState,
    isProActive: Boolean,
    activeProductId: String?,
    onPurchasePlan: (android.app.Activity, StorePlanInfo) -> Unit,
    onRestorePurchases: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianVoid)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("subscription_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = TextPrimary)
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text("Zeno Plans", style = MaterialTheme.typography.headlineMedium, color = TextPrimary)
            }

            // Free tier overview
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ObsidianSurface,
                border = BorderStroke(1.dp, ObsidianBorder),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = if (isProActive) "Zeno Pro Active" else "Current Plan: Free",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isProActive) ConfirmEmerald else TextPrimary
                    )
                    Text(
                        text = "Free includes built-in Gemini AI, instant voice commands, corner PiP, personal cloud sync, and optional Bring-Your-Own-Key for ChatGPT, Claude, and OpenRouter.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }

            // Real Google Play Billing plans
            billingState.plans.forEach { plan ->
                val isCurrentPlan = isProActive && activeProductId == plan.productId
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (isCurrentPlan) ConfirmEmerald.copy(alpha = 0.12f) else ObsidianSurface,
                    border = BorderStroke(
                        1.dp,
                        if (isCurrentPlan) ConfirmEmerald else IceCyan.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("plan_card_${plan.productId}")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (isCurrentPlan) Icons.Rounded.CheckCircle else Icons.Rounded.WorkspacePremium,
                                    contentDescription = null,
                                    tint = if (isCurrentPlan) ConfirmEmerald else IceCyan,
                                    modifier = Modifier.size(22.dp)
                                )
                                Text(plan.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(plan.priceLabel, style = MaterialTheme.typography.titleMedium, color = IceCyan)
                                Text(plan.billingPeriodLabel, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }
                        Text(plan.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                        Button(
                            onClick = {
                                val act = context.findActivity()
                                if (act != null) onPurchasePlan(act, plan)
                            },
                            enabled = !isCurrentPlan,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isCurrentPlan) ObsidianSurfaceHigh else IceCyan,
                                contentColor = if (isCurrentPlan) ConfirmEmerald else ObsidianVoid
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("buy_plan_${plan.productId}")
                        ) {
                            Text(
                                when {
                                    isCurrentPlan -> "Active Plan"
                                    plan.productDetails != null -> if (plan.isSubscription) "Subscribe" else "Buy Once"
                                    else -> "Requires Play Console Setup"
                                }
                            )
                        }
                    }
                }
            }

            billingState.statusMessage?.let { msg ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = ObsidianSurfaceHigh,
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRestorePurchases,
                    border = BorderStroke(1.dp, IceCyan.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("restore_purchases_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, tint = IceCyan, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Restore", color = IceCyan)
                }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val uri = Uri.parse("https://play.google.com/store/account/subscriptions")
                            context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    },
                    border = BorderStroke(1.dp, ObsidianBorder),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manage_subscriptions_button")
                ) {
                    Text("Manage in Play", color = TextPrimary)
                }
            }

            Text(
                text = "Billing is processed by Google Play Billing Library 7.1.1. Product IDs: zeno_pro_monthly, zeno_pro_yearly, and zeno_pro_lifetime. For production server-side receipt verification, add a Cloud Function calling the Google Play Developer API.",
                style = MaterialTheme.typography.bodySmall,
                color = TextMuted
            )
        }
    }
}

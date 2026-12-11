package com.shopnex.app

import android.os.Bundle
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import android.content.Intent
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.core.content.FileProvider
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import kotlinx.coroutines.flow.collectLatest
import com.shopnex.app.data.local.*
import com.shopnex.app.data.repository.ShopnexRepository
import com.shopnex.app.security.AuthResult
import com.shopnex.app.security.LocalAuthManager
import com.shopnex.app.security.PasswordRecoveryClient
import com.shopnex.app.invoice.InvoiceComposer
import com.shopnex.app.invoice.InvoicePdfGenerator
import com.shopnex.app.reports.ReportsScreen
import kotlinx.coroutines.launch
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.shopnex.app.backup.GoogleDriveAuth
import com.shopnex.app.backup.GoogleDriveBackupManager
import com.shopnex.app.backup.AutomaticDriveBackupWorker

private val Navy = Color(0xFF071A3A)
private val Silver = Color(0xFFD7E0EA)
private val ElectricBlue = Color(0xFF168BFF)

private data class ShopPalette(
    val id: String, val title: String, val background: Color,
    val surface: Color, val card: Color, val accent: Color,
    val secondary: Color, val selected: Color
)
private val ShopPalettes = listOf(
    ShopPalette("navy", "Navy Blue + Silver", Color(0xFF071A3A), Color(0xFF10264A), Color(0xFF17365D), Color(0xFF168BFF), Color(0xFFD7E0EA), Color(0xFF1B416D)),
    ShopPalette("emerald", "Emerald + Silver", Color(0xFF082B2A), Color(0xFF103D3A), Color(0xFF18534D), Color(0xFF2BC4A3), Color(0xFFD8E8E4), Color(0xFF21685E)),
    ShopPalette("burgundy", "Burgundy + Rose Gold", Color(0xFF2B101D), Color(0xFF421A2C), Color(0xFF5A263B), Color(0xFFE3A66F), Color(0xFFF0D8C8), Color(0xFF71334B)),
    ShopPalette("charcoal", "Charcoal + Silver", Color(0xFF171B22), Color(0xFF252C36), Color(0xFF333D4B), Color(0xFF8CB8FF), Color(0xFFE0E5EC), Color(0xFF46566B))
)
private val LocalShopPalette = staticCompositionLocalOf { ShopPalettes.first() }
private val LocalSetShopPalette = staticCompositionLocalOf<(String) -> Unit> { {} }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val authManager = LocalAuthManager(applicationContext)
        setContent {
            val prefs = remember { getSharedPreferences("shopnex_settings", MODE_PRIVATE) }
            var language by remember { mutableStateOf(prefs.getString("language", "en") ?: "en") }
            var paletteId by remember { mutableStateOf(prefs.getString("dashboard_palette", "navy") ?: "navy") }
            val palette = ShopPalettes.firstOrNull { it.id == paletteId } ?: ShopPalettes.first()
            CompositionLocalProvider(LocalShopPalette provides palette, LocalSetShopPalette provides { selected ->
                paletteId = selected
                prefs.edit().putString("dashboard_palette", selected).apply()
            }) {
            ShopLanguageProvider(language, { selected ->
                language = selected
                prefs.edit().putString("language", selected).apply()
            }) {
                ShopnexTheme { AuthGate(authManager) }
            }
            }
        }
    }
}

@Composable
private fun ShopnexTheme(content: @Composable () -> Unit) {
    val palette = LocalShopPalette.current
    MaterialTheme(colorScheme = darkColorScheme(
        primary = palette.accent, secondary = palette.secondary,
        background = palette.background, surface = palette.surface,
        onSurface = Color.White
    ), content = content)
}

@Composable
private fun AuthGate(auth: LocalAuthManager) {
    val scope = rememberCoroutineScope()
    var configured by remember { mutableStateOf<Boolean?>(null) }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var unlocked by remember { mutableStateOf(false) }
    var recoveryOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val recoveryClient = remember(context) { PasswordRecoveryClient(context) }


    LaunchedEffect(Unit) { configured = auth.isPasswordConfigured() }

    Surface(Modifier.fillMaxSize(), color = LocalShopPalette.current.background) {
        if (unlocked) {
            BusinessHome(ShopnexDatabase.getInstance(LocalContext.current))
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { ShopLanguageControl() }
                Icon(Icons.Default.Lock, contentDescription = "Secure login", tint = Silver, modifier = Modifier.size(42.dp))
                Spacer(Modifier.height(12.dp))
                Text(tx("SHOPNEX"), color = Silver, fontSize = 32.sp, fontWeight = FontWeight.Black)
                Text(tx("SMART BUSINESS MANAGEMENT"), color = ElectricBlue, fontSize = 11.sp, letterSpacing = 2.sp)
                Spacer(Modifier.height(28.dp))
                when (configured) {
                    null -> CircularProgressIndicator(color = ElectricBlue)
                    else -> {
                        if (recoveryOpen && configured == true) {
                            PasswordRecoveryScreen(
                                auth = auth,
                                client = recoveryClient,
                                onBack = { recoveryOpen = false },
                                onRecovered = { recoveryOpen = false; message = "Password reset successfully. Please log in." }
                            )
                        } else {
                        Text(tx(if (configured == false) "Create owner password" else "Owner login"), color = Color.White, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it; message = "" },
                            label = { Text(tx("Password")) },
                            visualTransformation = PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            singleLine = true
                        )
                        if (configured == false) {
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = confirm,
                                onValueChange = { confirm = it; message = "" },
                                label = { Text(tx("Confirm password")) },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                singleLine = true
                            )
                        }
                        if (message.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(tx(message), color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(16.dp))
                        Button(
                            enabled = !busy && password.isNotBlank(),
                            onClick = {
                                scope.launch {
                                    busy = true
                                    try {
                                        if (configured == false) {
                                            if (password != confirm) message = "Passwords do not match."
                                            else {
                                                auth.setInitialPassword(password.toCharArray())
                                                password = ""; confirm = ""
                                                configured = true
                                                message = "Password created. Please log in."
                                            }
                                        } else {
                                            when (val result = auth.authenticate(password.toCharArray())) {
                                                AuthResult.Success -> { unlocked = true; message = "" }
                                                AuthResult.NotConfigured -> { configured = false; message = "Create an owner password first." }
                                                is AuthResult.Invalid -> message = "Incorrect password. ${result.attemptsRemaining} attempts remaining."
                                                is AuthResult.Locked -> message = "Too many attempts. Try again in ${result.secondsRemaining} seconds."
                                            }
                                            password = ""
                                        }
                                    } catch (error: Exception) {
                                        message = error.message ?: "Unable to complete authentication."
                                    } finally { busy = false }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text(tx(if (configured == false) "Create Password" else "Login"))
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(tx("Passwords are stored locally as salted PBKDF2 hashes. Five failed attempts trigger a temporary lockout."), color = Silver, style = MaterialTheme.typography.bodySmall)
                        if (configured == true) {
                            TextButton(onClick = { recoveryOpen = true; message = "" }) { Text(tx("Forgot password? Recover by email or phone")) }
                        }
                        }
                    }
                }
            }
        }
    }
}


@Composable
private fun PasswordRecoveryScreen(
    auth: LocalAuthManager,
    client: PasswordRecoveryClient,
    onBack: () -> Unit,
    onRecovered: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var channel by remember { mutableStateOf("email") }
    var destination by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var codeSent by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(tx("Password Recovery"), color = Color.White, style = MaterialTheme.typography.titleLarge)
        Text(tx("Choose the recovery method that belongs to the shop owner."), color = Silver, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = channel == "email", onClick = { channel = "email"; codeSent = false }, label = { Text(tx("Gmail / Email")) })
            FilterChip(selected = channel == "phone", onClick = { channel = "phone"; codeSent = false }, label = { Text(tx("Mobile phone")) })
        }
        OutlinedTextField(
            value = destination, onValueChange = { destination = it; message = "" },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            label = { Text(tx(if (channel == "email") "Owner Gmail address" else "Owner phone number with country code")) },
            keyboardOptions = KeyboardOptions(keyboardType = if (channel == "email") KeyboardType.Email else KeyboardType.Phone)
        )
        if (codeSent) {
            OutlinedTextField(value = code, onValueChange = { code = it.filter(Char::isDigit).take(8) }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tx("Verification code")) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(value = newPassword, onValueChange = { newPassword = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tx("New password (minimum 6 characters)")) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            OutlinedTextField(value = confirmPassword, onValueChange = { confirmPassword = it }, modifier = Modifier.fillMaxWidth(), singleLine = true, label = { Text(tx("Confirm new password")) }, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        }
        if (message.isNotBlank()) Text(tx(message), color = Color(0xFFFFB4AB), style = MaterialTheme.typography.bodySmall)
        Button(
            modifier = Modifier.fillMaxWidth(), enabled = !busy && destination.isNotBlank() && (!codeSent || (code.isNotBlank() && newPassword.length >= 6 && confirmPassword.isNotBlank())),
            onClick = {
                scope.launch {
                    busy = true
                    message = ""
                    try {
                        if (!codeSent) {
                            message = client.requestCode(channel, destination)
                            codeSent = true
                        } else {
                            if (newPassword != confirmPassword) throw IllegalArgumentException("Passwords do not match.")
                            client.verifyCodeAndReset(channel, destination, code, newPassword)
                            auth.replacePasswordAfterVerifiedRecovery(newPassword.toCharArray())
                            onRecovered()
                        }
                    } catch (e: Exception) {
                        message = e.message ?: "Could not complete password recovery."
                    } finally { busy = false }
                }
            }
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else Text(tx(if (codeSent) "Verify code & reset password" else "Send recovery code"))
        }
        TextButton(onClick = onBack) { Text(tx("Back to login")) }
        Text(tx("The verification code is generated and checked by the secure server, not by this phone."), color = Silver, style = MaterialTheme.typography.bodySmall)
    }
}

private enum class BusinessSection(val label: String) { DASHBOARD("Dashboard"), PRODUCTS("Products"), CUSTOMERS("Customers"), SUPPLIERS("Suppliers"), STOCK("Stock"), SALES("Sales"), PURCHASE("Purchase"), EXPENSE("Expense"), PAYMENTS("Payments / Ledger"), RETURNS("Sales / Purchase Returns"), MORE("More / Reports"), SHOP_PROFILE("Shop / Invoice Settings"), THEME("Dashboard Theme & Colors"), APP_ICON("Change App Icon"), BACKUP("Google Drive Backup") }

@Composable
private fun BusinessHome(database: ShopnexDatabase) {
    val context = LocalContext.current
    val repository = remember(database) { ShopnexRepository(database) }
    var section by remember { mutableStateOf(BusinessSection.DASHBOARD) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val navigationScope = rememberCoroutineScope()
    var products by remember { mutableStateOf(emptyList<ProductEntity>()) }
    var customers by remember { mutableStateOf(emptyList<CustomerEntity>()) }
    var suppliers by remember { mutableStateOf(emptyList<SupplierEntity>()) }
    var sales by remember { mutableStateOf(emptyList<SaleEntity>()) }
    var purchases by remember { mutableStateOf(emptyList<PurchaseEntity>()) }
    var expenses by remember { mutableStateOf(emptyList<ExpenseEntity>()) }
    var saleReturns by remember { mutableStateOf(emptyList<SaleReturnEntity>()) }
    var paymentLedger by remember { mutableStateOf(emptyList<PartyPaymentEntity>()) }
    var shopProfile by remember { mutableStateOf<ShopProfileEntity?>(null) }
    LaunchedEffect(repository) {
        launch { repository.observeProducts().collectLatest { products = it } }
        launch { repository.observeCustomers().collectLatest { customers = it } }
        launch { repository.observeSuppliers().collectLatest { suppliers = it } }
        launch { repository.observeSales().collectLatest { sales = it } }
        launch { repository.observePurchases().collectLatest { purchases = it } }
        launch { repository.observeExpenses().collectLatest { expenses = it } }
        launch { database.returnsDao().observeSaleReturns().collectLatest { saleReturns = it } }
        launch { repository.observePaymentLedger().collectLatest { paymentLedger = it } }
        launch { repository.observeShopProfile().collectLatest { shopProfile = it } }
    }
    LaunchedEffect(shopProfile) {
        if (shopProfile == null) repository.saveShopProfile(ShopProfileEntity(shopName = "Bella Cosmetics & Gift Center"))
    }
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = LocalShopPalette.current.surface, drawerContentColor = LocalShopPalette.current.secondary) {
                Text(tx("SHOPNEX"), color = Silver, fontSize = 25.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(start = 22.dp, top = 24.dp, bottom = 4.dp))
                Text(tx("SMART BUSINESS MANAGEMENT"), color = ElectricBlue, fontSize = 9.sp, letterSpacing = 1.4.sp, modifier = Modifier.padding(start = 22.dp, bottom = 18.dp))
                Divider(color = Color(0xFF294568))
                BusinessSection.entries.forEach { item ->
                    NavigationDrawerItem(
                        icon = { Icon(businessSectionIcon(item), contentDescription = null) },
                        label = { Text(tx(item.label)) },
                        selected = section == item,
                        onClick = {
                            section = item
                            navigationScope.launch { drawerState.close() }
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
                        colors = NavigationDrawerItemDefaults.colors(
                            selectedContainerColor = LocalShopPalette.current.selected,
                            selectedIconColor = Color.White,
                            selectedTextColor = Color.White,
                            unselectedIconColor = Silver,
                            unselectedTextColor = Silver
                        )
                    )
                }
            }
        }
    ) {
      Column(Modifier.fillMaxSize().background(LocalShopPalette.current.background).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ShopLanguageControl()
            IconButton(onClick = { navigationScope.launch { drawerState.open() } }) {
                Icon(Icons.Default.Menu, contentDescription = "Open navigation", tint = Silver)
            }
            Column {
                Text(tx("SHOPNEX"), color = Silver, fontSize = 25.sp, fontWeight = FontWeight.Black)
                Text(tx("SMART BUSINESS MANAGEMENT"), color = ElectricBlue, fontSize = 9.sp, letterSpacing = 1.5.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        when (section) {
            BusinessSection.DASHBOARD -> DashboardScreen(products, customers, suppliers, sales, purchases, expenses, saleReturns, shopProfile, onNavigate = { section = it })
            BusinessSection.PRODUCTS -> ProductScreen(repository, products)
            BusinessSection.CUSTOMERS -> CustomerLedgerScreen(repository, customers)
            BusinessSection.SUPPLIERS -> ContactScreen("Supplier", suppliers.map { Triple(it.id, it.name, it.phone.orEmpty()) }, { id, name, phone -> repository.saveSupplier(SupplierEntity(id = id, name = name, phone = phone.ifBlank { null })) })
            BusinessSection.STOCK -> StockScreen(repository, products)
            BusinessSection.SALES -> Column(Modifier.weight(1f)) {
                InvoiceComposer(products, customers.map { it.id to it.name }, modifier = Modifier.weight(1f), onSave = { invoice, customerId, customerName, customerPhone, lines, discount, paid ->
                    repository.createSale(invoice, customerId, customerName.ifBlank { null }, customerPhone.ifBlank { null }, lines, discount, paid)
                }, onScanCode = { code -> repository.findProductByScanCode(code) })
                Divider()
                Text(tx("Saved invoices (${sales.size})"), color = Silver, style = MaterialTheme.typography.titleMedium)
                LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(sales, key = { it.id }) { sale ->
                        Card {
                            Column(Modifier.fillMaxWidth().padding(10.dp)) {
                                Text("${sale.invoiceNumber} • ${sale.customerName ?: "Walk-in"}", fontWeight = FontWeight.Bold)
                                Text(tx("Total Rs ${sale.grandTotal} • Balance Rs ${sale.remainingBalance}"))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    TextButton(onClick = { shareSavedInvoice(database, sale.id, InvoicePdfGenerator.Paper.A4, context) }) { Text(tx("A4 PDF / Share")) }
                                    TextButton(onClick = { shareSavedInvoice(database, sale.id, InvoicePdfGenerator.Paper.MM_58, context) }) { Text(tx("58mm Receipt")) }
                                    TextButton(onClick = { shareSavedInvoice(database, sale.id, InvoicePdfGenerator.Paper.MM_80, context) }) { Text(tx("80mm Receipt PDF")) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    DirectBluetoothPrintButton(database, sale, 58)
                                    DirectBluetoothPrintButton(database, sale, 80)
                                }
                            }
                        }
                    }
                }
            }
            BusinessSection.PURCHASE -> TransactionScreen("Purchase", products, emptyList(), suppliers.map { it.id to it.name }, purchases.map { "Purchase #${it.id} • Rs ${it.grandTotal}" }) { productId, qty, price, party, discount, paid ->
                val product = products.firstOrNull { it.id == productId } ?: throw IllegalArgumentException("Select a valid product")
                repository.createPurchase(null, party.ifBlank { null }, listOf(com.shopnex.app.data.repository.PurchaseDraftLine(product.id, product.name, qty, price)), discount, paid)
            }
            BusinessSection.EXPENSE -> ExpenseScreen(repository, expenses)
            BusinessSection.PAYMENTS -> PaymentsScreen(repository, sales, purchases, paymentLedger)
            BusinessSection.RETURNS -> ReturnsScreen(repository, sales, purchases)
            BusinessSection.MORE -> ReportsScreen(database)
            BusinessSection.SHOP_PROFILE -> ShopProfileScreen(repository, shopProfile)
            BusinessSection.THEME -> DashboardThemeSettingsScreen()
            BusinessSection.APP_ICON -> AppIconSettingsScreen()
            BusinessSection.BACKUP -> GoogleDriveBackupScreen(database)
        }
      }
    }
}


private data class LauncherIconOption(val id: String, val title: String, val component: String, val previewColor: Color)
private val LauncherIconOptions = listOf(
    LauncherIconOption("navy", "Navy Blue", "com.shopnex.app.LauncherNavy", Color(0xFF071A3A)),
    LauncherIconOption("emerald", "Emerald Green", "com.shopnex.app.LauncherEmerald", Color(0xFF082B2A)),
    LauncherIconOption("burgundy", "Burgundy", "com.shopnex.app.LauncherBurgundy", Color(0xFF2B101D)),
    LauncherIconOption("silver", "Charcoal Silver", "com.shopnex.app.LauncherSilver", Color(0xFF252C36))
)

@Composable
private fun AppIconSettingsScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("shopnex_settings", android.content.Context.MODE_PRIVATE) }
    var selected by remember { mutableStateOf(prefs.getString("launcher_icon", "navy") ?: "navy") }
    var message by remember { mutableStateOf("") }
    val palette = LocalShopPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(tx("Change App Icon"), color = palette.secondary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(tx("Choose one of the built-in SHOPNEX launcher icons. Android may take a short time to refresh the icon on the home screen."), color = palette.secondary, style = MaterialTheme.typography.bodyMedium)
        LauncherIconOptions.forEach { option ->
            Card(onClick = {
                try {
                    val pm = context.packageManager
                    // Enable the new launcher entry before disabling the previous one.
                    pm.setComponentEnabledSetting(ComponentName(context, option.component), PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
                    LauncherIconOptions.filter { it.id != option.id }.forEach { other ->
                        pm.setComponentEnabledSetting(ComponentName(context, other.component), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
                    }
                    selected = option.id
                    prefs.edit().putString("launcher_icon", option.id).apply()
                    message = tx("App icon changed. If it does not update immediately, wait a moment or restart the launcher.")
                } catch (e: Exception) {
                    message = tx("Could not change app icon. Please restart the app and try again.")
                }
            }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = palette.surface), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(52.dp).background(option.previewColor, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Image(painter = painterResource(id = R.drawable.shopnex_logo), contentDescription = null, modifier = Modifier.fillMaxSize().padding(4.dp), contentScale = ContentScale.Fit)
                    }
                    Column(Modifier.weight(1f)) {
                        Text(tx(option.title), color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (selected == option.id) tx("Currently selected") else tx("Tap to apply"), color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (selected == option.id) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = palette.accent)
                }
            }
        }
        if (message.isNotBlank()) Text(message, color = palette.secondary, style = MaterialTheme.typography.bodySmall)
        Text(tx("Android launcher icons must be bundled in the app. A new APK is required to add a completely new uploaded icon design."), color = palette.secondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DashboardThemeSettingsScreen() {
    val current = LocalShopPalette.current
    val setPalette = LocalSetShopPalette.current
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(tx("Dashboard Theme & Colors"), color = current.secondary, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text(tx("Choose a color theme for the dashboard. Your selection is saved automatically and remains active when you reopen the app."), color = current.secondary, style = MaterialTheme.typography.bodyMedium)
        ShopPalettes.forEach { palette ->
            val selected = palette.id == current.id
            Card(onClick = { setPalette(palette.id) }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = palette.surface), border = if (selected) androidx.compose.foundation.BorderStroke(2.dp, palette.accent) else null, shape = RoundedCornerShape(16.dp)) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        listOf(palette.background, palette.surface, palette.card, palette.accent, palette.secondary).forEach { color -> Box(Modifier.size(25.dp).background(color, RoundedCornerShape(7.dp))) }
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(tx(palette.title), color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(if (selected) tx("Currently selected") else tx("Tap to apply"), color = palette.secondary, style = MaterialTheme.typography.bodySmall)
                    }
                    if (selected) Icon(Icons.Default.CheckCircle, contentDescription = null, tint = palette.accent)
                }
            }
        }
        Text(tx("The selected theme changes dashboard backgrounds, cards, highlights and chart accents. Language selection is independent."), color = current.secondary, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DirectBluetoothPrintButton(database: ShopnexDatabase, sale: SaleEntity, widthMm: Int) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var devices by remember { mutableStateOf(emptyList<android.bluetooth.BluetoothDevice>()) }
    var selected by remember { mutableStateOf<android.bluetooth.BluetoothDevice?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun loadPrinters() {
        runCatching { devices = com.shopnex.app.invoice.BluetoothThermalPrinter.pairedPrinters(context) }
            .onFailure { message = it.message ?: "Could not read paired Bluetooth devices." }
        if (devices.isEmpty() && message.isBlank()) message = "No paired printer found. Pair the printer in Android Bluetooth settings first."
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) loadPrinters() else message = "Bluetooth permission was denied."
    }
    Column {
        OutlinedButton(enabled = !busy, onClick = {
            message = ""
            if (com.shopnex.app.invoice.BluetoothThermalPrinter.hasConnectPermission(context)) loadPrinters()
            else if (android.os.Build.VERSION.SDK_INT >= 31) permission.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
            else loadPrinters()
        }) { Text(tx("Print $widthMm mm Bluetooth")) }
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue, style = MaterialTheme.typography.bodySmall)
    }
    if (devices.isNotEmpty()) AlertDialog(
        onDismissRequest = { devices = emptyList() },
        title = { Text(tx("Select paired Bluetooth printer")) },
        text = { Column { devices.forEach { device -> TextButton(onClick = { selected = device; devices = emptyList() }) { Text("${device.name ?: "Bluetooth printer"} • ${device.address}") } } } },
        confirmButton = { TextButton(onClick = { devices = emptyList() }) { Text(tx("Close")) }
        }
    )
    selected?.let { device ->
        AlertDialog(
            onDismissRequest = { selected = null },
            title = { Text(tx("Print invoice")) },
            text = { Text("Send invoice ${sale.invoiceNumber} to ${device.name ?: device.address} on $widthMm mm paper?") },
            confirmButton = {
                TextButton(enabled = !busy, onClick = {
                    scope.launch {
                        busy = true
                        runCatching {
                            val items = database.salesDao().getItems(sale.id)
                            com.shopnex.app.invoice.BluetoothThermalPrinter.print(context, device, sale, items, widthMm)
                        }.onSuccess { message = "Print data sent to ${device.name ?: "printer"}." }
                            .onFailure { message = it.message ?: "Bluetooth printing failed." }
                        busy = false; selected = null
                    }
                }) { Text(tx(if (busy) "Printing…" else "Print")) }
            },
            dismissButton = { TextButton(onClick = { selected = null }) { Text(tx("Cancel")) } }
        )
    }
}

@Composable
private fun ReturnsScreen(repository: ShopnexRepository, sales: List<SaleEntity>, purchases: List<PurchaseEntity>) {
    var mode by remember { mutableStateOf("SALE") }
    var saleId by remember { mutableLongStateOf(0L) }
    var purchaseId by remember { mutableLongStateOf(0L) }
    var itemId by remember { mutableLongStateOf(0L) }
    var quantity by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var saleItems by remember { mutableStateOf(emptyList<SaleItemEntity>()) }
    var purchaseItems by remember { mutableStateOf(emptyList<PurchaseItemEntity>()) }
    var menu by remember { mutableStateOf(false) }
    var itemMenu by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val selectedSale = sales.firstOrNull { it.id == saleId }
    val selectedPurchase = purchases.firstOrNull { it.id == purchaseId }
    val selectedItemName = if (mode == "SALE") saleItems.firstOrNull { it.id == itemId }?.productName else purchaseItems.firstOrNull { it.id == itemId }?.productName
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(tx("Sales & Purchase Returns"), color = Silver, style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(mode == "SALE", { mode = "SALE"; saleId = 0; purchaseId = 0; itemId = 0; saleItems = emptyList(); purchaseItems = emptyList(); message = "" }, label = { Text(tx("Customer Return")) })
            FilterChip(mode == "PURCHASE", { mode = "PURCHASE"; saleId = 0; purchaseId = 0; itemId = 0; saleItems = emptyList(); purchaseItems = emptyList(); message = "" }, label = { Text(tx("Return to Supplier")) })
        }
        OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
            Text(if (mode == "SALE") selectedSale?.let { "${it.invoiceNumber} • ${it.customerName ?: "Walk-in"}" } ?: "Select original sales invoice" else selectedPurchase?.let { "Purchase #${it.id} • ${it.supplierName ?: "Supplier"}" } ?: "Select original purchase")
        }
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            if (mode == "SALE") sales.filter { !it.isCancelled }.forEach { sale -> DropdownMenuItem(text = { Text("${sale.invoiceNumber} • Rs ${sale.grandTotal}") }, onClick = { saleId = sale.id; itemId = 0; menu = false; scope.launch { saleItems = repository.getSaleInvoice(sale.id)?.second.orEmpty() } }) }
            else purchases.forEach { purchase -> DropdownMenuItem(text = { Text(tx("Purchase #${purchase.id} • Rs ${purchase.grandTotal}")) }, onClick = { purchaseId = purchase.id; itemId = 0; menu = false; scope.launch { purchaseItems = repository.getPurchaseInvoice(purchase.id)?.second.orEmpty() } }) }
        }
        if ((mode == "SALE" && saleId != 0L) || (mode == "PURCHASE" && purchaseId != 0L)) {
            OutlinedButton(onClick = { itemMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(selectedItemName ?: "Select item to return") }
            DropdownMenu(expanded = itemMenu, onDismissRequest = { itemMenu = false }) {
                if (mode == "SALE") saleItems.forEach { item -> DropdownMenuItem(text = { Text("${item.productName} • Sold ${item.quantity}") }, onClick = { itemId = item.id; itemMenu = false }) }
                else purchaseItems.forEach { item -> DropdownMenuItem(text = { Text("${item.productName} • Purchased ${item.quantity}") }, onClick = { itemId = item.id; itemMenu = false }) }
            }
            OutlinedTextField(quantity, { quantity = it }, label = { Text(tx("Return quantity")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(note, { note = it }, label = { Text(tx("Reason / Note (optional)")) }, modifier = Modifier.fillMaxWidth())
            if (message.isNotBlank()) Text(tx(message), color = if (message.startsWith("Saved")) ElectricBlue else Color(0xFFFF8A80))
            Button(enabled = !busy && itemId != 0L && (quantity.toDoubleOrNull() ?: 0.0) > 0.0, onClick = {
                val qty = quantity.toDoubleOrNull() ?: 0.0
                scope.launch {
                    busy = true
                    runCatching { if (mode == "SALE") repository.createSalesReturn(saleId, mapOf(itemId to qty), note.ifBlank { null }) else repository.createPurchaseReturn(purchaseId, mapOf(itemId to qty), note.ifBlank { null }) }
                        .onSuccess { message = "Saved successfully. Stock and return records updated."; quantity = ""; itemId = 0L; note = "" }
                        .onFailure { message = it.message ?: "Return could not be saved." }
                    busy = false
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save Return") }
        }
        Text(tx("A sales return adds returned stock back to inventory. A supplier return removes the quantity from inventory. The app prevents returning more than the original quantity."), color = Silver, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun PaymentsScreen(repository: ShopnexRepository, sales: List<SaleEntity>, purchases: List<PurchaseEntity>, ledger: List<PartyPaymentEntity>) {
    var selectedSale by remember { mutableStateOf(0L) }
    var selectedPurchase by remember { mutableStateOf(0L) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val openSales = sales.filter { !it.isCancelled && it.remainingBalance > 0L }
    val openPurchases = purchases.filter { it.remainingBalance > 0L }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text(tx("Customer & Supplier Payment Ledger"), color = Silver, style = MaterialTheme.typography.titleLarge)
        Text(tx("Receive outstanding customer balances"), color = Silver, fontWeight = FontWeight.Bold)
        var saleMenu by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { saleMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(openSales.firstOrNull { it.id == selectedSale }?.let { "${it.invoiceNumber} • ${it.customerName ?: "Walk-in"} • Due Rs ${it.remainingBalance}" } ?: "Select invoice") }
        DropdownMenu(expanded = saleMenu, onDismissRequest = { saleMenu = false }) { openSales.forEach { sale -> DropdownMenuItem(text = { Text("${sale.invoiceNumber} • Due Rs ${sale.remainingBalance}") }, onClick = { selectedSale = sale.id; selectedPurchase = 0L; saleMenu = false }) } }
        Text(tx("Pay outstanding supplier balance"), color = Silver, fontWeight = FontWeight.Bold)
        var purchaseMenu by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { purchaseMenu = true }, modifier = Modifier.fillMaxWidth()) { Text(openPurchases.firstOrNull { it.id == selectedPurchase }?.let { "Purchase #${it.id} • ${it.supplierName ?: "Supplier"} • Due Rs ${it.remainingBalance}" } ?: "Select purchase") }
        DropdownMenu(expanded = purchaseMenu, onDismissRequest = { purchaseMenu = false }) { openPurchases.forEach { purchase -> DropdownMenuItem(text = { Text("Purchase #${purchase.id} • Due Rs ${purchase.remainingBalance}") }, onClick = { selectedPurchase = purchase.id; selectedSale = 0L; purchaseMenu = false }) } }
        OutlinedTextField(amount, { amount = it }, label = { Text(tx("Payment amount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(note, { note = it }, label = { Text(tx("Note (optional)")) }, modifier = Modifier.fillMaxWidth())
        Button(enabled = !busy && (selectedSale != 0L || selectedPurchase != 0L), onClick = {
            val value = amount.toLongOrNull()
            if (value == null || value <= 0L) message = "Enter a valid payment amount."
            else scope.launch {
                busy = true
                runCatching { if (selectedSale != 0L) repository.receiveCustomerPayment(selectedSale, value, note.ifBlank { null }) else repository.paySupplier(selectedPurchase, value, note.ifBlank { null }) }
                    .onSuccess { message = "Payment saved and outstanding balance updated."; amount = ""; note = ""; selectedSale = 0L; selectedPurchase = 0L }
                    .onFailure { message = it.message ?: "Payment could not be saved." }
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving..." else "Save Payment") }
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
        Divider()
        Text(tx("Outstanding customer invoices"), color = Silver, fontWeight = FontWeight.Bold)
        openSales.forEach { Text("${it.invoiceNumber} • ${it.customerName ?: "Walk-in"} • Rs ${it.remainingBalance}", color = Silver, style = MaterialTheme.typography.bodySmall) }
        Text(tx("Outstanding supplier purchases"), color = Silver, fontWeight = FontWeight.Bold)
        openPurchases.forEach { Text("Purchase #${it.id} • ${it.supplierName ?: "Supplier"} • Due Rs ${it.remainingBalance}", color = Silver, style = MaterialTheme.typography.bodySmall) }
        Divider()
        Text(tx("Recent Ledger Entries"), color = Silver, fontWeight = FontWeight.Bold)
        if (ledger.isEmpty()) Text(tx("No payment or return-credit entries yet."), color = Silver)
        ledger.take(50).forEach { entry ->
            val label = when (entry.paymentType) {
                "CUSTOMER_RECEIPT" -> "Customer receipt"
                "SUPPLIER_PAYMENT" -> "Supplier payment"
                "CUSTOMER_REFUND_DUE" -> "Customer refund / credit due"
                "SUPPLIER_CREDIT_DUE" -> "Supplier credit due"
                else -> entry.paymentType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }
            }
            Text("$label • ${entry.partyName} • Rs ${entry.amount} • ${java.text.DateFormat.getDateInstance().format(java.util.Date(entry.occurredAt))}", color = Silver, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun GoogleDriveBackupScreen(database: ShopnexDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val auth = remember { GoogleDriveAuth(context) }
    val manager = remember { GoogleDriveBackupManager(context) }
    var account by remember { mutableStateOf<com.google.android.gms.auth.api.signin.GoogleSignInAccount?>(null) }
    var token by remember { mutableStateOf<String?>(null) }
    var backups by remember { mutableStateOf(emptyList<GoogleDriveBackupManager.DriveBackup>()) }
    var message by remember { mutableStateOf("Connect the owner's Google account to use secure Drive app-data backups.") }
    var busy by remember { mutableStateOf(false) }
    val signIn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        runCatching { auth.accountFromResult(result.data) }.onSuccess { signed ->
            account = signed
            if (signed == null) message = "Google sign-in was cancelled."
            else scope.launch {
                busy = true
                runCatching { auth.accessToken(signed) }.onSuccess { token = it; AutomaticDriveBackupWorker.schedule(context); message = "Connected: ${signed.email ?: "Google account"}. Automatic backup is scheduled when internet is available." }
                    .onFailure { message = it.message ?: "Google authorization failed." }
                busy = false
            }
        }.onFailure { message = it.message ?: "Google sign-in failed." }
    }
    LaunchedEffect(Unit) {
        val previous = com.google.android.gms.auth.api.signin.GoogleSignIn.getLastSignedInAccount(context)
        if (previous != null) {
            account = previous
            AutomaticDriveBackupWorker.schedule(context)
            runCatching { auth.accessToken(previous) }.onSuccess { token = it }
        }
    }
    val lastBackup = context.getSharedPreferences("shopnex_backup", android.content.Context.MODE_PRIVATE).getLong("last_success_epoch", 0L)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tx("Google Drive Backup & Restore"), color = Silver, style = MaterialTheme.typography.titleLarge)
        Text(account?.email ?: "No Google account connected", color = Silver)
        Text(if (lastBackup > 0L) "Last automatic backup: ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(lastBackup))}" else "No successful automatic backup recorded yet", color = Silver, style = MaterialTheme.typography.bodySmall)
        Button(enabled = !busy, onClick = { runCatching { signIn.launch(auth.signInIntent()) }.onFailure { message = it.message ?: "OAuth setup required." } }, modifier = Modifier.fillMaxWidth()) { Text(tx("Connect Google Account")) }
        Button(enabled = !busy && token != null, onClick = { scope.launch { busy = true; runCatching { manager.createAndUpload(database, token!!) }.onSuccess {
            context.getSharedPreferences("shopnex_backup", android.content.Context.MODE_PRIVATE).edit().putLong("last_success_epoch", System.currentTimeMillis()).apply()
            message = "Backup uploaded: ${it.name}"
        }.onFailure { message = it.message ?: "Backup failed." }; busy = false } }, modifier = Modifier.fillMaxWidth()) { Text(tx("Back Up Now")) }
        OutlinedButton(enabled = !busy && token != null, onClick = { scope.launch { busy = true; runCatching { manager.listBackups(token!!) }.onSuccess { backups = it; message = "Found ${it.size} SHOPNEX backup(s)." }.onFailure { message = it.message ?: "Could not list backups." }; busy = false } }, modifier = Modifier.fillMaxWidth()) { Text(tx("Find Backups")) }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        Text(tx(message), color = ElectricBlue, style = MaterialTheme.typography.bodySmall)
        backups.forEach { backup ->
            Card {
                Column(Modifier.fillMaxWidth().padding(12.dp)) {
                    Text(backup.name, fontWeight = FontWeight.Bold)
                    Text(backup.createdTime, style = MaterialTheme.typography.bodySmall)
                    TextButton(enabled = !busy, onClick = { scope.launch {
                        busy = true
                        runCatching {
                            val file = manager.downloadBackup(backup, token!!)
                            database.close()
                            manager.restoreDownloadedBackup(file)
                        }.onSuccess { message = "Restore completed. Close and reopen SHOPNEX to load restored data." }
                            .onFailure { message = it.message ?: "Restore failed." }
                        busy = false
                    } }) { Text(tx("Restore this backup")) }
                }
            }
        }
        Text(tx("Automatic backup is scheduled approximately every 24 hours and is retried when internet becomes available. Backups include the local database, language/theme/icon preferences, and invoice logo. The owner password is not included. Backups are stored in the private SHOPNEX app-data area of Google Drive. Restore replaces local business data and settings; force-stop and reopen SHOPNEX afterward."), color = Silver, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ShopProfileScreen(repository: ShopnexRepository, profile: ShopProfileEntity?) {
    val context = LocalContext.current
    var name by remember(profile) { mutableStateOf(profile?.shopName?.takeIf { it.isNotBlank() } ?: "Bella Cosmetics & Gift Center") }
    var address by remember(profile) { mutableStateOf(profile?.address.orEmpty()) }
    var mobile by remember(profile) { mutableStateOf(profile?.mobileNumber.orEmpty()) }
    var showName by remember(profile) { mutableStateOf(profile?.showShopNameOnInvoice ?: true) }
    var showAddress by remember(profile) { mutableStateOf(profile?.showAddressOnInvoice ?: true) }
    var showMobile by remember(profile) { mutableStateOf(profile?.showMobileOnInvoice ?: true) }
    var showLogo by remember(profile) { mutableStateOf(profile?.showLogoOnInvoice ?: true) }
    var logoPath by remember(profile) { mutableStateOf(profile?.logoPath) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val target = File(context.filesDir, "shopnex_invoice_logo")
            context.contentResolver.openInputStream(uri).use { input -> requireNotNull(input) { "Could not read selected image." }.use { source -> target.outputStream().use { source.copyTo(it) } } }
            logoPath = target.absolutePath
            message = "Invoice logo selected. Save the profile to apply it."
        }.onFailure { message = it.message ?: "Logo selection failed." }
    }
    val logoBitmap = remember(logoPath) { logoPath?.let { path -> BitmapFactory.decodeFile(path)?.asImageBitmap() } }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(tx("Shop Owner Profile & Invoice Settings"), color = Silver, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text(tx("Shop name")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(address, { address = it }, label = { Text(tx("Shop address")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(mobile, { mobile = it }, label = { Text(tx("Mobile number")) }, modifier = Modifier.fillMaxWidth())
        Text(tx("Show on invoice"), color = Silver, fontWeight = FontWeight.Bold)
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showName, { showName = it }); Text(tx("Shop name")) }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showLogo, { showLogo = it }); Text(tx("Shop logo")) }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showAddress, { showAddress = it }); Text(tx("Address")) }
        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(showMobile, { showMobile = it }); Text(tx("Mobile number")) }
        Button(onClick = { logoPicker.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }) { Text(tx("Choose Shop Logo")) }
        logoBitmap?.let { Image(bitmap = it, contentDescription = "Invoice shop logo", modifier = Modifier.size(100.dp)) }
        Button(onClick = { scope.launch { runCatching { repository.saveShopProfile(ShopProfileEntity(shopName = name.trim(), logoPath = logoPath, address = address.trim().ifBlank { null }, mobileNumber = mobile.trim().ifBlank { null }, showShopNameOnInvoice = showName, showLogoOnInvoice = showLogo, showAddressOnInvoice = showAddress, showMobileOnInvoice = showMobile)); message = "Shop profile saved." }.onFailure { message = it.message ?: "Save failed." } } }) { Text(tx("Save Shop Profile")) }
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
    }
}

private fun shareSavedInvoice(database: ShopnexDatabase, saleId: Long, paper: InvoicePdfGenerator.Paper, context: android.content.Context) {
    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
        runCatching {
            val repo = ShopnexRepository(database)
            val invoice = repo.getSaleInvoice(saleId) ?: throw IllegalArgumentException("Invoice not found")
            val profile = repo.getShopProfile()
            val file = InvoicePdfGenerator.create(context, invoice.first, invoice.second, profile, paper)
            val uri = InvoicePdfGenerator.shareUri(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(Intent.createChooser(intent, "Share invoice PDF").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}

@Composable
private fun TransactionScreen(title: String, products: List<ProductEntity>, customers: List<Pair<Long,String>>, suppliers: List<Pair<Long,String>>, records: List<String>, save: suspend (Long, Double, Long, String, Long, Long) -> Unit) {
    var productId by remember { mutableStateOf(products.firstOrNull()?.id?.toString().orEmpty()) }
    var quantity by remember { mutableStateOf("1") }; var price by remember { mutableStateOf("") }
    var party by remember { mutableStateOf("") }; var discount by remember { mutableStateOf("0") }; var paid by remember { mutableStateOf("0") }
    var message by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(products) { if (productId.isBlank()) productId = products.firstOrNull()?.id?.toString().orEmpty() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tx("New $title"), color = Silver, style = MaterialTheme.typography.titleLarge)
        var expanded by remember { mutableStateOf(false) }
        val selected = products.firstOrNull { it.id.toString() == productId }
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) { Text(selected?.name ?: "Select product") }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) { products.forEach { p -> DropdownMenuItem(text = { Text("${p.name} (Stock ${p.quantity})") }, onClick = { productId = p.id.toString(); price = (if (title == "Sales") p.salePrice else p.purchasePrice).toString(); expanded = false }) } }
        OutlinedTextField(quantity, { quantity = it }, label = { Text(tx("Quantity")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(price, { price = it }, label = { Text(if (title == "Sales") "Unit sale price (PKR)" else "Unit purchase cost (PKR)") }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(party, { party = it }, label = { Text(if (title == "Sales") "Customer name (optional)" else "Supplier name (optional)") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(discount, { discount = it }, label = { Text(tx("Overall discount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(paid, { paid = it }, label = { Text(tx("Paid amount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
        Button(enabled = !busy && selected != null, onClick = {
            val id = productId.toLongOrNull() ?: 0L; val q = quantity.toDoubleOrNull(); val unit = price.toLongOrNull(); val disc = discount.toLongOrNull(); val pay = paid.toLongOrNull()
            if (q == null || q <= 0 || unit == null || unit < 0 || disc == null || disc < 0 || pay == null || pay < 0) message = "Enter valid quantity and amounts."
            else { busy = true; scope.launch { runCatching { save(id, q, unit, party, disc, pay); message = "$title saved successfully." }.onFailure { message = it.message ?: "Could not save $title." }; busy = false } }
        }, modifier = Modifier.fillMaxWidth()) { Text(if (busy) "Saving…" else "Save $title") }
        Divider()
        Text(tx("Recent $title (${records.size})"), color = Silver, style = MaterialTheme.typography.titleMedium)
        records.take(30).forEach { Text(it, color = Color.White, modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) }
    }
}

@Composable
private fun ExpenseScreen(repository: ShopnexRepository, expenses: List<ExpenseEntity>) {
    var title by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }; var note by remember { mutableStateOf("") }; var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tx("Add Expense"), color = Silver, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(title, { title = it }, label = { Text(tx("Expense title")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(amount, { amount = it }, label = { Text(tx("Amount (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(note, { note = it }, label = { Text(tx("Note (optional)")) }, modifier = Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
        Button(enabled = title.isNotBlank() && (amount.toLongOrNull() ?: 0L) > 0, onClick = { scope.launch { runCatching { repository.saveExpense(ExpenseEntity(title = title.trim(), amount = amount.toLong(), note = note.ifBlank { null })); title = ""; amount = ""; note = ""; message = "Expense saved." }.onFailure { message = it.message ?: "Expense save failed." } } }, modifier = Modifier.fillMaxWidth()) { Text(tx("Save Expense")) }
        Divider(); Text(tx("Expenses (${expenses.size})"), color = Silver, style = MaterialTheme.typography.titleMedium)
        expenses.forEach { Text("${it.title} • Rs ${it.amount}", color = Color.White, modifier = Modifier.padding(vertical = 4.dp)) }
    }
}

@Composable
private fun ProductScreen(repository: ShopnexRepository, products: List<ProductEntity>) {
    var editing by remember { mutableStateOf<ProductEntity?>(null) }
    var name by remember(editing) { mutableStateOf(editing?.name.orEmpty()) }
    var barcode by remember(editing) { mutableStateOf(editing?.barcode.orEmpty()) }
    var qr by remember(editing) { mutableStateOf(editing?.qrCode.orEmpty()) }
    var quantity by remember(editing) { mutableStateOf(editing?.quantity?.toString() ?: "0") }
    var purchase by remember(editing) { mutableStateOf(editing?.purchasePrice?.toString() ?: "0") }
    var sale by remember(editing) { mutableStateOf(editing?.salePrice?.toString() ?: "0") }
    var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (editing == null) "Add Product" else "Edit Product", color = Silver, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text(tx("Product name")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(barcode, { barcode = it }, label = { Text(tx("Barcode")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(qr, { qr = it }, label = { Text(tx("QR code")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(quantity, { quantity = it }, label = { Text(tx("Opening stock / quantity")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        OutlinedTextField(purchase, { purchase = it }, label = { Text(tx("Purchase price (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(sale, { sale = it }, label = { Text(tx("Sale price (PKR)")) }, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        if (error.isNotBlank()) Text(tx(error), color = Color(0xFFFFB4AB))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val qty = quantity.toDoubleOrNull(); val buy = purchase.toLongOrNull(); val sell = sale.toLongOrNull()
                if (name.isBlank() || qty == null || buy == null || sell == null || qty < 0 || buy < 0 || sell < 0) error = "Enter valid product details."
                else { error = ""; val item = ProductEntity(id = editing?.id ?: 0, name = name.trim(), barcode = barcode.trim().ifBlank { null }, qrCode = qr.trim().ifBlank { null }, quantity = qty, purchasePrice = buy, salePrice = sell); scope.launch { runCatching { repository.saveProduct(item); editing = null }.onFailure { error = it.message ?: "Could not save product." } } }
            }) { Text(tx("Save Product")) }
            if (editing != null) OutlinedButton(onClick = { editing = null }) { Text(tx("Cancel")) }
        }
        Divider()
        Text(tx("Products (${products.size})"), color = Silver, style = MaterialTheme.typography.titleMedium)
        products.forEach { product ->
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(product.name, color = Color.White, fontWeight = FontWeight.Bold); Text(tx("Stock: ${product.quantity}  •  Sale: Rs ${product.salePrice}"), color = Silver, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { editing = product }) { Text(tx("Edit")) }
                    TextButton(onClick = { scope.launch { repository.deleteProduct(product.id) } }) { Text(tx("Delete"), color = Color(0xFFFF8A80)) }
                }
            }
        }
    }
}



private fun businessSectionIcon(section: BusinessSection): androidx.compose.ui.graphics.vector.ImageVector = when (section) {
    BusinessSection.DASHBOARD -> Icons.Default.Dashboard
    BusinessSection.PRODUCTS -> Icons.Default.Inventory2
    BusinessSection.CUSTOMERS -> Icons.Default.People
    BusinessSection.SUPPLIERS -> Icons.Default.LocalShipping
    BusinessSection.STOCK -> Icons.Default.Warehouse
    BusinessSection.SALES -> Icons.Default.PointOfSale
    BusinessSection.PURCHASE -> Icons.Default.ShoppingCart
    BusinessSection.EXPENSE -> Icons.Default.ReceiptLong
    BusinessSection.PAYMENTS -> Icons.Default.Payments
    BusinessSection.RETURNS -> Icons.Default.AssignmentReturn
    BusinessSection.MORE -> Icons.Default.Assessment
    BusinessSection.SHOP_PROFILE -> Icons.Default.Storefront
    BusinessSection.THEME -> Icons.Default.Palette
    BusinessSection.APP_ICON -> Icons.Default.Apps
    BusinessSection.BACKUP -> Icons.Default.CloudUpload
}

@Composable
private fun DashboardScreen(
    products: List<ProductEntity>, customers: List<CustomerEntity>, suppliers: List<SupplierEntity>,
    sales: List<SaleEntity>, purchases: List<PurchaseEntity>, expenses: List<ExpenseEntity>, saleReturns: List<SaleReturnEntity>,
    shopProfile: ShopProfileEntity?, onNavigate: (BusinessSection) -> Unit
) {
    val today = java.time.LocalDate.now()
    val zone = java.time.ZoneId.systemDefault()
    val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val todaySales = sales.filter { it.occurredAt in todayStart until tomorrowStart && !it.isCancelled }.sumOf { it.grandTotal }
    val todayPurchases = purchases.filter { it.occurredAt in todayStart until tomorrowStart }.sumOf { it.grandTotal }
    val todayExpenses = expenses.filter { it.occurredAt in todayStart until tomorrowStart }.sumOf { it.amount }
    val todayReturns = saleReturns.filter { it.occurredAt in todayStart until tomorrowStart }.sumOf { it.totalAmount }
    val week = (6 downTo 0).map { offset ->
        val day = today.minusDays(offset.toLong())
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val until = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        day to sales.filter { it.occurredAt in from until until && !it.isCancelled }.sumOf { it.grandTotal }
    }
    val maxDaily = (week.maxOfOrNull { it.second } ?: 0L).coerceAtLeast(1L)
    val topProducts = products.sortedByDescending { it.quantity }.take(4)
    val bestCustomers = sales.filter { !it.isCancelled && !it.customerName.isNullOrBlank() }
        .groupBy { it.customerName!! }.map { (name, entries) -> name to entries.sumOf { it.grandTotal } }
        .sortedByDescending { it.second }.take(4)
    var search by remember { mutableStateOf("") }
    var showNotifications by remember { mutableStateOf(false) }
    val shopName = shopProfile?.shopName?.takeIf { it.isNotBlank() } ?: "Bella Cosmetics & Gift Center"
    val quickActions = listOf(
        Triple("Purchase", BusinessSection.PURCHASE, Icons.Default.ShoppingCart),
        Triple("Sales", BusinessSection.SALES, Icons.Default.PointOfSale),
        Triple("Expense", BusinessSection.EXPENSE, Icons.Default.ReceiptLong),
        Triple("More", BusinessSection.MORE, Icons.Default.Apps),
        Triple("Products", BusinessSection.PRODUCTS, Icons.Default.Inventory2),
        Triple("Customers", BusinessSection.CUSTOMERS, Icons.Default.People),
        Triple("Suppliers", BusinessSection.SUPPLIERS, Icons.Default.LocalShipping),
        Triple("Stock / Inventory", BusinessSection.STOCK, Icons.Default.Warehouse),
        Triple("Reports", BusinessSection.MORE, Icons.Default.Assessment),
        Triple("Barcode Scanner", BusinessSection.SALES, Icons.Default.QrCodeScanner)
    )
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Business identity and dashboard controls
        Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(20.dp)) {
            Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.shopnex_logo),
                    contentDescription = "SHOPNEX logo",
                    modifier = Modifier.size(54.dp),
                    contentScale = ContentScale.Fit
                )
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    Text(shopName, color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                    Text(tx("Business Dashboard"), color = Silver, style = MaterialTheme.typography.bodySmall)
                    Text(java.text.DateFormat.getDateInstance(java.text.DateFormat.FULL).format(java.util.Date()), color = ElectricBlue, style = MaterialTheme.typography.labelSmall)
                }
                IconButton(onClick = { showNotifications = !showNotifications }) {
                    Icon(Icons.Default.Notifications, contentDescription = "Notifications", tint = Silver)
                }
            }
        }
        if (showNotifications) {
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.card)) {
                Column(Modifier.padding(12.dp)) {
                    Text(tx("Business reminders"), color = Color.White, fontWeight = FontWeight.Bold)
                    Text(tx("Low stock products: ${products.count { it.quantity <= 5 }}"), color = Silver)
                    Text(tx("Customer outstanding: Rs ${sales.sumOf { it.remainingBalance }}"), color = Silver)
                    Text(tx("Supplier outstanding: Rs ${purchases.sumOf { it.remainingBalance }}"), color = Silver)
                }
            }
        }
        OutlinedTextField(
            value = search, onValueChange = { search = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(tx("Search products, customers, invoices...")) }, leadingIcon = { Icon(Icons.Default.Search, null) },
            shape = RoundedCornerShape(14.dp), colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                focusedBorderColor = ElectricBlue, unfocusedBorderColor = Color(0xFF49617F),
                focusedLeadingIconColor = Silver, unfocusedLeadingIconColor = Silver,
                focusedPlaceholderColor = Silver, unfocusedPlaceholderColor = Silver
            )
        )
        if (search.isNotBlank()) {
            val matches = products.filter { it.name.contains(search, true) }.take(3)
            val customerMatches = customers.filter { it.name.contains(search, true) }.take(2)
            val invoiceMatches = sales.filter { it.invoiceNumber.contains(search, true) }.take(2)
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface)) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tx("Search results"), color = Silver, fontWeight = FontWeight.Bold)
                    matches.forEach { Text(tx("Product: ${it.name} • Stock ${it.quantity}"), color = Color.White) }
                    customerMatches.forEach { Text(tx("Customer: ${it.name}"), color = Color.White) }
                    invoiceMatches.forEach { Text(tx("Invoice: ${it.invoiceNumber} • Rs ${it.grandTotal}"), color = Color.White) }
                    if (matches.isEmpty() && customerMatches.isEmpty() && invoiceMatches.isEmpty()) Text(tx("No matching records"), color = Silver)
                }
            }
        }
        // Main quick statistics
        Text(tx("Quick Statistics"), color = Silver, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DashboardMetric("Today's Sales", "Rs $todaySales", Modifier.weight(1f), Icons.Default.TrendingUp)
            DashboardMetric("Today's Returns", "Rs $todayReturns", Modifier.weight(1f), Icons.Default.AssignmentReturn)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DashboardMetric("Today's Purchases", "Rs $todayPurchases", Modifier.weight(1f), Icons.Default.ShoppingBag)
            DashboardMetric("Today's Expenses", "Rs $todayExpenses", Modifier.weight(1f), Icons.Default.Payments)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DashboardMetric("Products / Stock", "${products.size} / ${products.sumOf { it.quantity }.toLong()}", Modifier.weight(1f), Icons.Default.Inventory2)
            DashboardMetric("Customers", customers.size.toString(), Modifier.weight(1f), Icons.Default.People)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            DashboardMetric("Suppliers", suppliers.size.toString(), Modifier.weight(1f), Icons.Default.LocalShipping)
            DashboardMetric("Invoices", sales.count { !it.isCancelled }.toString(), Modifier.weight(1f), Icons.Default.ReceiptLong)
        }
        // Action grid
        Text(tx("Quick Actions"), color = Silver, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        quickActions.chunked(3).forEach { rowActions ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                rowActions.forEach { (label, destination, icon) ->
                    Card(onClick = { onNavigate(destination) }, modifier = Modifier.weight(1f),
                        colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.card), shape = RoundedCornerShape(15.dp)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 13.dp, horizontal = 5.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Icon(icon, contentDescription = label, tint = Silver, modifier = Modifier.size(25.dp))
                            Text(tx(label), color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                repeat(3 - rowActions.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        // Sales graph
        DashboardSectionTitle("Sales Overview", "Last 7 days", Icons.Default.ShowChart)
        Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(18.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Rs ${week.sumOf { it.second }}", color = Color.White, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(tx("Total sales for the last seven days"), color = Silver, style = MaterialTheme.typography.bodySmall)
                week.forEach { (day, amount) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), color = Silver, modifier = Modifier.width(34.dp), style = MaterialTheme.typography.labelSmall)
                        Box(Modifier.weight(1f).height(12.dp).background(LocalShopPalette.current.selected, RoundedCornerShape(8.dp))) {
                            Box(Modifier.fillMaxWidth(amount.toFloat() / maxDaily.toFloat()).fillMaxHeight().background(LocalShopPalette.current.accent, RoundedCornerShape(8.dp)))
                        }
                        Text("${amount}", color = Color.White, modifier = Modifier.width(68.dp), style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.End)
                    }
                }
            }
        }
        // Featured stock items
        DashboardSectionTitle("Featured Products", "Top stock quantities", Icons.Default.Star)
        if (topProducts.isEmpty()) DashboardEmptyCard("No products added yet") else topProducts.forEach { product ->
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Inventory2, null, tint = ElectricBlue, modifier = Modifier.size(25.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text(product.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(tx("Sale price: Rs ${product.salePrice}"), color = Silver, style = MaterialTheme.typography.bodySmall)
                    }
                    Text(tx("${product.quantity} in stock"), color = if (product.quantity <= 5) Color(0xFFFFB86B) else Silver, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        // Calendar/event strip
        DashboardSectionTitle("Sales Event Calendar", "This week", Icons.Default.CalendarMonth)
        Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                (0..6).forEach { offset ->
                    val day = today.plusDays(offset.toLong())
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(day.dayOfWeek.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()), color = Silver, style = MaterialTheme.typography.labelSmall)
                        Surface(color = if (offset == 0) ElectricBlue else Color(0xFF1A3558), shape = RoundedCornerShape(10.dp)) {
                            Text(day.dayOfMonth.toString(), color = Color.White, modifier = Modifier.padding(horizontal = 9.dp, vertical = 8.dp), fontWeight = FontWeight.Bold)
                        }
                        if (sales.any { java.time.Instant.ofEpochMilli(it.occurredAt).atZone(zone).toLocalDate() == day })
                            Box(Modifier.padding(top = 4.dp).size(5.dp).background(ElectricBlue, RoundedCornerShape(50)))
                    }
                }
            }
        }
        // Valuable customers
        DashboardSectionTitle("Valuable Customers", "Ranked by recorded purchases", Icons.Default.EmojiEvents)
        if (bestCustomers.isEmpty()) DashboardEmptyCard("Customer purchase history will appear here") else bestCustomers.forEachIndexed { index, (name, amount) ->
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(14.dp)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = Color(0xFF1B416D), shape = RoundedCornerShape(10.dp)) {
                        Text("${index + 1}", color = Silver, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), fontWeight = FontWeight.Bold)
                    }
                    Text(name, color = Color.White, modifier = Modifier.weight(1f).padding(start = 10.dp), fontWeight = FontWeight.SemiBold)
                    Text("Rs $amount", color = ElectricBlue, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text("Outstanding customer balances: Rs ${sales.sumOf { it.remainingBalance }}", color = Silver, style = MaterialTheme.typography.bodySmall)
        Text("Outstanding supplier balances: Rs ${purchases.sumOf { it.remainingBalance }}", color = Silver, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DashboardSectionTitle(title: String, subtitle: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(20.dp))
        Text(title, color = Silver, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(start = 7.dp))
        Text(subtitle, color = ElectricBlue, style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun DashboardEmptyCard(message: String) {
    Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(14.dp)) {
        Text(tx(message), color = Silver, modifier = Modifier.fillMaxWidth().padding(14.dp), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun DashboardMetric(label: String, value: String, modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Card(modifier = modifier, colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), shape = RoundedCornerShape(16.dp)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(icon, contentDescription = null, tint = ElectricBlue, modifier = Modifier.size(21.dp))
            Text(tx(label), color = Silver, style = MaterialTheme.typography.labelSmall)
            Text(value, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun CustomerLedgerScreen(repository: ShopnexRepository, customers: List<CustomerEntity>) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<CustomerEntity?>(null) }
    var history by remember { mutableStateOf(emptyList<Pair<SaleEntity, List<SaleItemEntity>>>()) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(selected?.id) {
        val customer = selected
        history = if (customer == null) emptyList() else repository.getCustomerPurchaseHistory(customer.id)
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(tx("Customer Ledger & Purchase History"), color = Silver, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text(tx("Customer name")) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it }, label = { Text(tx("Mobile number")) }, modifier = Modifier.fillMaxWidth())
        Button(enabled = name.isNotBlank(), onClick = { scope.launch { runCatching { repository.saveCustomer(CustomerEntity(name = name.trim(), phone = phone.trim().ifBlank { null })); name = ""; phone = ""; message = "Customer saved." }.onFailure { message = it.message ?: "Save failed." } } }) { Text(tx("Add Customer")) }
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
        Divider()
        Text(tx("Customers (${customers.size}) — tap a name to view purchases"), color = Silver, fontWeight = FontWeight.Bold)
        customers.forEach { customer ->
            Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(customer.name, color = Color.White, fontWeight = FontWeight.Bold); Text(customer.phone ?: "No mobile", color = Silver, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { selected = customer }) { Text(tx("History")) }
                }
            }
        }
        selected?.let { customer ->
            Divider()
            Text("${customer.name} — Purchase History", color = Silver, style = MaterialTheme.typography.titleMedium)
            val total = history.sumOf { it.first.grandTotal }
            Text(tx("Invoices: ${history.size}   •   Total purchases: Rs $total"), color = ElectricBlue)
            if (history.isEmpty()) Text(tx("No saved purchases for this customer yet."), color = Silver)
            history.forEach { (sale, lines) ->
                Card {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("${sale.invoiceNumber} • ${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sale.occurredAt))}", fontWeight = FontWeight.Bold)
                        lines.forEach { line -> Text("${line.productName} × ${line.quantity}  —  Rs ${line.lineTotal}", style = MaterialTheme.typography.bodySmall) }
                        Text(tx("Total Rs ${sale.grandTotal} • Paid Rs ${sale.paidAmount} • Due Rs ${sale.remainingBalance}"), color = ElectricBlue)
                        TextButton(onClick = { selected = null; history = emptyList() }) { Text(tx("Close history")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ContactScreen(title: String, records: List<Triple<Long, String, String>>, save: suspend (Long, String, String) -> Unit) {
    var editingId by remember { mutableLongStateOf(0L) }; var name by remember { mutableStateOf("") }; var phone by remember { mutableStateOf("") }; var error by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (editingId == 0L) "Add $title" else "Edit $title", color = Silver, style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(name, { name = it }, label = { Text("$title name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it }, label = { Text(tx("Mobile number")) }, modifier = Modifier.fillMaxWidth())
        if (error.isNotBlank()) Text(tx(error), color = Color(0xFFFFB4AB))
        Button(onClick = { scope.launch { runCatching { save(editingId, name.trim(), phone.trim()); editingId = 0; name = ""; phone = ""; error = "" }.onFailure { error = it.message ?: "Save failed" } } }, enabled = name.isNotBlank()) { Text(tx("Save $title")) }
        Divider()
        Text(tx("${title}s (${records.size})"), color = Silver, style = MaterialTheme.typography.titleMedium)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(records, key = { it.first }) { record -> Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface)) {
                Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(record.second, color = Color.White); Text(record.third, color = Silver, style = MaterialTheme.typography.bodySmall) }
                    TextButton(onClick = { editingId = record.first; name = record.second; phone = record.third }) { Text(tx("Edit")) }
                }
            } }
        }
    }
}

@Composable
private fun StockScreen(repository: ShopnexRepository, products: List<ProductEntity>) {
    val scope = rememberCoroutineScope(); var message by remember { mutableStateOf("") }
    // Stock screen layout
    Column(Modifier.fillMaxSize()) {
        Text(tx("Stock / Inventory"), color = Silver, style = MaterialTheme.typography.titleLarge)
        Text(tx("Current stock is stored locally and available offline."), color = Silver, style = MaterialTheme.typography.bodySmall)
        if (message.isNotBlank()) Text(tx(message), color = ElectricBlue)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(products, key = { it.id }) { product ->
                Card(colors = CardDefaults.cardColors(containerColor = LocalShopPalette.current.surface)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text(product.name, color = Color.White, fontWeight = FontWeight.Bold)
                        Text(tx("Available: ${product.quantity}"), color = Silver)
                        Row {
                            TextButton(onClick = { scope.launch { runCatching { repository.adjustProductStock(product.id, 1.0); message = "Stock increased for ${product.name}" }.onFailure { message = it.message ?: "Stock update failed" } } }) { Text(tx("+1")) }
                            TextButton(onClick = { scope.launch { runCatching { repository.adjustProductStock(product.id, -1.0); message = "Stock reduced for ${product.name}" }.onFailure { message = it.message ?: "Stock update failed" } } }) { Text(tx("−1")) }
                        }
                    }
                }
            }
        }
    }
}

package com.example.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.example.ui.screens.settings.DemoLedger
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.screens.home.*
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.categories.CategoriesScreen
import com.example.ui.screens.categories.CategoriesViewModel
import com.example.ui.screens.calculators.CalculatorsScreen
import com.example.ui.screens.calculators.prefill
import com.example.ui.screens.dashboard.DashboardScreen
import com.example.ui.screens.dashboard.DashboardViewModel
import com.example.ui.screens.expenses.ExpensesScreen
import com.example.ui.screens.expenses.ExpensesViewModel
import com.example.ui.screens.monthlyupdate.MonthlyUpdateScreen
import com.example.ui.screens.monthlyupdate.MonthlyUpdateViewModel
import com.example.ui.screens.more.MoreScreen
import com.example.ui.screens.portfolio.PortfolioScreen
import com.example.ui.screens.portfolio.PortfolioViewModel
import com.example.ui.screens.recurring.RecurringCashFlowScreen
import com.example.ui.screens.recurring.RecurringCashFlowViewModel
import com.example.ui.screens.reports.ReportsScreen
import com.example.ui.screens.reports.ReportsViewModel
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.settings.SettingsViewModel
import com.example.ui.screens.loans.LoansScreen
import com.example.ui.screens.loans.LoansViewModel
import com.example.ui.screens.insurance.InsuranceScreen
import com.example.ui.screens.insurance.InsuranceViewModel
import com.example.ui.screens.creditcards.CreditCardsScreen
import com.example.ui.screens.creditcards.CreditCardsViewModel
import com.example.ui.screens.cashback.CashbackRefundScreen
import com.example.ui.screens.cashback.CashbackRefundViewModel
import com.example.ui.screens.moneylent.MoneyLentScreen
import com.example.ui.theme.*

import com.example.ui.screens.security.AppLockScreen
import com.example.util.SecurityManager
import androidx.compose.ui.platform.LocalContext
import com.example.data.local.AppDatabase
import com.example.data.repository.PortfolioRepository
import com.example.data.repository.UserProfileRepository
import com.example.ui.components.AutoBackupPermissionPromptDialog
import com.example.util.AutoBackupManager
import com.example.util.FinancialPrivacyManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class Screen(val route: String, val title: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    object Tax : Screen("tax", "Tax Planner", Icons.Filled.Calculate, Icons.Outlined.Calculate)
    object Review : Screen("review", "Review", Icons.Filled.Insights, Icons.Outlined.Insights)
    object Dashboard : Screen("dashboard", "Dashboard", Icons.Filled.Dashboard, Icons.Outlined.Dashboard)
    object Portfolio : Screen("portfolio", "Holdings", Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet)
    object MonthlyUpdate : Screen("monthly_update", "Entry", Icons.Filled.EditCalendar, Icons.Outlined.EditCalendar)
    object Expenses : Screen("expenses", "Expenses", Icons.Filled.ReceiptLong, Icons.Outlined.ReceiptLong)
    object More : Screen("more", "More", Icons.Filled.GridView, Icons.Outlined.GridView)
    
    // Sub-screens accessible from More & Dashboard
    object Calculators : Screen("calculators", "Calculators", Icons.Filled.Calculate, Icons.Outlined.Calculate)
    object RecurringFlows : Screen("recurring_flows", "SIPs & Recurring", Icons.Filled.Repeat, Icons.Outlined.Repeat)
    object Loans : Screen("loans", "Loans", Icons.Filled.AccountBalance, Icons.Outlined.AccountBalance)
    object Insurance : Screen("insurance", "Insurance", Icons.Filled.Shield, Icons.Outlined.Shield)
    object CreditCards : Screen("credit_cards", "Cards", Icons.Filled.CreditCard, Icons.Outlined.CreditCard)
    object CashbackRefund : Screen("cashback_refund", "Cashback", Icons.Filled.Savings, Icons.Outlined.Savings)
    object MoneyLent : Screen("money_lent", "Money Lent", Icons.Filled.Handshake, Icons.Outlined.Handshake)
    object Reports : Screen("reports", "Reports", Icons.Filled.InsertChart, Icons.Outlined.InsertChart)
    object Categories : Screen("categories", "Categories", Icons.Filled.Category, Icons.Outlined.Category)
    object Settings : Screen("settings", "Settings", Icons.Filled.Settings, Icons.Outlined.Settings)
}

val primaryBottomNavScreens = listOf(
    Screen.Dashboard,
    Screen.Portfolio,
    Screen.MonthlyUpdate,
    Screen.Expenses,
    Screen.Reports,
    Screen.Tax,
    Screen.CreditCards,
    Screen.CashbackRefund,
    Screen.MoneyLent,
    Screen.Loans,
    Screen.Insurance,
    Screen.Review,
    Screen.More
)

@Composable
fun MainAppContainer() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        FinancialPrivacyManager.init(context)
    }

    val securityManager = remember { SecurityManager.getInstance(context) }
    var isUnlocked by remember { mutableStateOf(!securityManager.isAppLockEnabled) }

    if (!isUnlocked && securityManager.isAppLockEnabled) {
        AppLockScreen(
            securityManager = securityManager,
            onUnlocked = { isUnlocked = true }
        )
        return
    }

    // Open and migrate Room before constructing screen view models and observers.
    var attempt by remember { mutableStateOf(0) }
    var ready by remember(attempt) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(attempt) {
        ready = try {
            withContext(Dispatchers.IO) {
                PortfolioRepository(AppDatabase.getInstance(context)).ensureDefaults()
            }
            true
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            throw cancel
        } catch (_: Exception) { false }
    }
    if (ready != true) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            if (ready == false) {
                Text("Couldn’t open your saved portfolio. Check device storage and try again.")
                TextButton({ attempt++ }) { Text("Retry") }
            } else {
                androidx.compose.material3.CircularProgressIndicator()
                Text("Loading your portfolio…", Modifier.padding(top = 16.dp))
            }
        }
        return
    }

    val settings: SettingsViewModel = viewModel()
    val demo by settings.demo.collectAsStateWithLifecycle()
    val screenOwner = demo ?: checkNotNull(LocalViewModelStoreOwner.current)
    key(demo != null) {
        CompositionLocalProvider(LocalViewModelStoreOwner provides screenOwner) {
            PortfolioNavigation(settings, demo)
        }
    }
}

@Composable
private fun PortfolioNavigation(settingsViewModel: SettingsViewModel, demo: DemoLedger?) {
    val context = LocalContext.current
    val db = demo?.db ?: AppDatabase.getInstance(context)
    val application = context.applicationContext as android.app.Application
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val wealth: WealthViewModel = viewModel { WealthViewModel(application, db) }
    val owner by wealth.owner.collectAsStateWithLifecycle()
    val month by wealth.month.collectAsStateWithLifecycle()
    val family by wealth.family.collectAsStateWithLifecycle()
    val person = family.people.find { it.id == owner }
    var profilePicker by remember { mutableStateOf(false) }
    if (profilePicker) Profiles(family.people, owner, wealth) { profilePicker = false }

    // Capture the owner for every write, including work that finishes after a switch.
    val dashboardViewModel: DashboardViewModel = viewModel(key = "Dashboard:$owner") { DashboardViewModel(application, owner, db) }
    val monthlyUpdateViewModel: MonthlyUpdateViewModel = viewModel(key = "MonthlyUpdate:$owner") { MonthlyUpdateViewModel(application, owner, db) }
    val portfolioViewModel: PortfolioViewModel = viewModel(key = "Portfolio:$owner") { PortfolioViewModel(application, owner, db) }
    val expensesViewModel: ExpensesViewModel = viewModel(key = "Expenses:$owner") { ExpensesViewModel(application, owner, db) }
    val reportsViewModel: ReportsViewModel = viewModel(key = "Reports:$owner") { ReportsViewModel(application, owner, db) }
    val categoriesViewModel: CategoriesViewModel = viewModel { CategoriesViewModel(application, db) }
    val recurringViewModel: RecurringCashFlowViewModel = viewModel(key = "RecurringCashFlow:$owner") { RecurringCashFlowViewModel(application, owner, db) }
    val loansViewModel: LoansViewModel = viewModel(key = "Loans:$owner") { LoansViewModel(application, owner, db) }
    val insuranceViewModel: InsuranceViewModel = viewModel(key = "Insurance:$owner") { InsuranceViewModel(application, owner, db) }
    val creditCardsViewModel: CreditCardsViewModel = viewModel(key = "CreditCards:$owner") { CreditCardsViewModel(application, owner, db) }
    val cashbackRefundViewModel: CashbackRefundViewModel = viewModel(key = "CashbackRefund:$owner") { CashbackRefundViewModel(application, owner, db) }
    val coroutineScope = rememberCoroutineScope()

    // Daily Auto-Backup: Prompt user on first run & trigger background daily backup
    var showAutoBackupPrompt by remember {
        mutableStateOf(
            !AutoBackupManager.isAutoBackupConfigured(context) ||
            (!AutoBackupManager.hasRequiredPermissions(context) && AutoBackupManager.isAutoBackupEnabled(context) && AutoBackupManager.getLastBackupTimestamp(context) == 0L)
        )
    }

    LaunchedEffect(demo) {
        if (demo == null && AutoBackupManager.isAutoBackupEnabled(context)) {
            withContext(Dispatchers.IO) {
                try {
                    AutoBackupManager.checkAndPerformDailyBackup(
                        context = context.applicationContext,
                        repository = PortfolioRepository(db),
                        profileRepository = UserProfileRepository(context.applicationContext),
                        force = false
                    )
                } catch (_: Exception) {}
            }
        }
    }

    if (demo == null && showAutoBackupPrompt && currentRoute == Screen.Settings.route) {
        AutoBackupPermissionPromptDialog(
            onDismiss = { showAutoBackupPrompt = false },
            onEnabled = {
                showAutoBackupPrompt = false
                settingsViewModel.setDailyAutoBackupEnabled(true)
                coroutineScope.launch {
                    try {
                        val result = withContext(Dispatchers.IO) {
                            AutoBackupManager.checkAndPerformDailyBackup(
                                context = context.applicationContext,
                                repository = PortfolioRepository(db),
                                profileRepository = UserProfileRepository(context.applicationContext),
                                force = true
                            )
                        }
                        if (result.success) {
                            android.widget.Toast.makeText(
                                context,
                                "✓ Daily backup saved to Documents / ${AutoBackupManager.FOLDER_NAME}",
                                android.widget.Toast.LENGTH_LONG
                            ).show()
                        }
                    } catch (_: Exception) {}
                }
            }
        )
    }

    val isMainTab = currentRoute in primaryBottomNavScreens.map { it.route }

    LifecycleResumeEffect(Unit) {
        wealth.resume()
        onPauseOrDispose { }
    }
    LaunchedEffect(owner, month) {
        portfolioViewModel.scopeTo(owner, month.toString())
        monthlyUpdateViewModel.scopeTo(owner, month.toString())
    }
    LaunchedEffect(currentRoute, month, owner) {
        when (currentRoute) {
            Screen.RecurringFlows.route -> recurringViewModel.loadData(month.toString())
            Screen.MonthlyUpdate.route -> monthlyUpdateViewModel.selectSnapshot(month.toString())
            Screen.Expenses.route -> expensesViewModel.selectSnapshot(month.toString())
            Screen.Dashboard.route, Screen.Calculators.route -> dashboardViewModel.selectSnapshot(month.toString())
            Screen.Reports.route -> reportsViewModel.setPeriodB(month.toString())
        }
    }

    val navScrollState = rememberScrollState()
    val selectedIndex = primaryBottomNavScreens.indexOfFirst { screen ->
        if (screen == Screen.More) {
            currentRoute in listOf(
                Screen.More.route,
                Screen.Calculators.route,
                Screen.RecurringFlows.route,
                Screen.Categories.route,
                Screen.Settings.route
            )
        } else {
            currentRoute == screen.route
        }
    }

    LaunchedEffect(selectedIndex) {
        if (selectedIndex >= 0) {
            val density = context.resources.displayMetrics.density
            val itemWidthPx = (72 * density).toInt()
            val targetScroll = (selectedIndex * itemWidthPx - (120 * density).toInt()).coerceAtLeast(0)
            navScrollState.animateScrollTo(targetScroll)
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        topBar = {
            if (demo != null) {
                Row(Modifier.fillMaxWidth().background(Color(0xFFFFF2CB)).statusBarsPadding().padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Demo · ${person?.name ?: "Household"}", Modifier.weight(1f).clickable { profilePicker = true }
                        .padding(vertical = 12.dp), color = Color(0xFF624000), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    TextButton(onClick = settingsViewModel::exitDemo, modifier = Modifier.testTag("exit_demo")) {
                        Text("Exit demo")
                    }
                }
            } else if ((isMainTab && currentRoute != Screen.Review.route) || currentRoute == Screen.RecurringFlows.route) {
                Surface(color = HighDensityPrimaryContainer) {
                    Row(Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 44.dp)
                        .clickable { profilePicker = true }.testTag("switch_profile")
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.People, null, tint = HighDensityPrimary, modifier = Modifier.size(19.dp))
                        Text(person?.name ?: "Household", Modifier.weight(1f), fontWeight = FontWeight.Bold,
                            color = HighDensityOnPrimaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (owner == null) "All profiles" else "Switch profile", color = HighDensityPrimary, fontSize = 13.sp)
                        Icon(Icons.Default.ExpandMore, "Switch profile", tint = HighDensityPrimary)
                    }
                }
            }
        },
        bottomBar = {
            if (isMainTab) {
                Surface(
                    color = Color.White,
                    shadowElevation = 10.dp,
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0))
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .height(66.dp)
                            .horizontalScroll(navScrollState)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        primaryBottomNavScreens.forEach { screen ->
                            val isSelected = when (screen) {
                                Screen.More -> currentRoute in listOf(
                                    Screen.More.route,
                                    Screen.Calculators.route,
                                    Screen.RecurringFlows.route,
                                    Screen.Categories.route,
                                    Screen.Settings.route
                                )
                                else -> currentRoute == screen.route
                            }

                            Box(
                                modifier = Modifier
                                    .widthIn(min = 66.dp)
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (screen == Screen.Tax) wealth.reviewTab.value = 3
                                        if (screen == Screen.Review) wealth.reviewTab.value = 0
                                        if (currentRoute != screen.route) {
                                            navController.navigate(screen.route) {
                                                popUpTo(navController.graph.findStartDestination().id) {
                                                    saveState = true
                                                }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    }
                                    .padding(horizontal = 4.dp)
                                    .testTag("nav_item_${screen.route}"),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (isSelected) HighDensityPrimaryContainer else Color.Transparent)
                                            .padding(horizontal = 14.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isSelected) screen.selectedIcon else screen.unselectedIcon,
                                            contentDescription = screen.title,
                                            tint = if (isSelected) HighDensityPrimary else Color(0xFF64748B),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(3.dp))
                                    Text(
                                        text = screen.title,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 10.5.sp,
                                            letterSpacing = (-0.1).sp
                                        ),
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) HighDensityPrimary else Color(0xFF64748B),
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        key(owner) {
        NavHost(
            navController = navController,
            startDestination = Screen.Dashboard.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding).consumeWindowInsets(innerPadding)
        ) {
            composable(Screen.Tax.route) {
                WealthHome(wealth, portfolioViewModel,
                    entry = { navController.navigate(Screen.MonthlyUpdate.route) },
                    reports = { navController.navigate(Screen.Reports.route) },
                    detailed = { navController.popBackStack(Screen.Dashboard.route, false) })
            }
            composable(Screen.Review.route) {
                WealthHome(wealth, portfolioViewModel,
                    entry = { navController.navigate(Screen.MonthlyUpdate.route) },
                    reports = { navController.navigate(Screen.Reports.route) },
                    detailed = { navController.popBackStack(Screen.Dashboard.route, false) })
            }
            composable(Screen.Dashboard.route) {
                var importing by remember { mutableStateOf(false) }
                if (importing) com.example.ui.screens.portfolio.InvestmentImportDialog(
                    portfolioViewModel, { importing = false }) { id, date ->
                    wealth.owner.value = id.ifBlank { null }
                    wealth.month.value = java.time.YearMonth.parse(date)
                    dashboardViewModel.selectSnapshot(date)
                }
                DashboardScreen(
                    recapLabel = person?.name ?: "Household",
                    demo = demo != null,
                    householdDebt = family.debts,
                    onImport = { importing = true },
                    onReview = { navController.navigate(Screen.Review.route) { launchSingleTop = true } },
                    onSelectMonth = { wealth.month.value = java.time.YearMonth.parse(it) },
                    viewModel = dashboardViewModel,
                    onNavigateToMonthlyUpdate = {
                        navController.navigate(Screen.MonthlyUpdate.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToExpenses = {
                        navController.navigate(Screen.Expenses.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToPortfolio = {
                        navController.navigate(Screen.Portfolio.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToRecurring = {
                        navController.navigate(Screen.RecurringFlows.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToLoans = {
                        navController.navigate(Screen.Loans.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToInsurance = {
                        navController.navigate(Screen.Insurance.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToCashbackRefund = {
                        navController.navigate(Screen.CashbackRefund.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToMoneyLent = {
                        navController.navigate(Screen.MoneyLent.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToReports = {
                        navController.navigate(Screen.Reports.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.Portfolio.route) {
                PortfolioScreen(
                    viewModel = portfolioViewModel,
                    profileName = person?.name ?: "Household",
                    onImported = { id, date -> wealth.owner.value = id.ifBlank { null }; wealth.month.value = java.time.YearMonth.parse(date) },
                    onNavigateToMonthlyUpdate = {
                        navController.navigate(Screen.MonthlyUpdate.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.MonthlyUpdate.route) {
                MonthlyUpdateScreen(
                    viewModel = monthlyUpdateViewModel,
                    person = person,
                    people = family.people,
                    onSelectMonth = { wealth.month.value = java.time.YearMonth.parse(it) },
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                            }
                        }
                    }
                )
            }

            composable(Screen.Expenses.route) {
                ExpensesScreen(
                    viewModel = expensesViewModel,
                    onSelectMonth = { wealth.month.value = java.time.YearMonth.parse(it) }
                )
            }

            composable(Screen.More.route) {
                if (demo != null) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("Sample portfolio", style = MaterialTheme.typography.titleLarge)
                        Text("Exit the demo to access personal settings and backups.")
                        TextButton({ navController.navigate(Screen.RecurringFlows.route) }) { Text("SIPs & recurring") }
                        TextButton({ navController.navigate(Screen.Categories.route) }) { Text("Categories") }
                        TextButton({ navController.navigate(Screen.Calculators.route) }) { Text("Calculators") }
                    }
                } else MoreScreen(
                    settingsViewModel = settingsViewModel,
                    portfolioViewModel = portfolioViewModel,
                    onNavigateToCalculators = { navController.navigate(Screen.Calculators.route) },
                    onNavigateToRecurring = { navController.navigate(Screen.RecurringFlows.route) },
                    onNavigateToCategories = { navController.navigate(Screen.Categories.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onImported = { id, date ->
                        wealth.owner.value = id.ifBlank { null }
                        wealth.month.value = java.time.YearMonth.parse(date)
                        navController.navigate(Screen.Portfolio.route)
                    }
                )
            }

            composable(Screen.Calculators.route) {
                val data by dashboardViewModel.uiState.collectAsStateWithLifecycle()
                val prefill = data.prefill()
                if (data.loadFailed) TextButton(onClick = dashboardViewModel::loadInitialData) { Text("Retry loading portfolio") }
                else if (prefill == null || prefill.plan?.month != month) androidx.compose.material3.LinearProgressIndicator()
                else CalculatorsScreen(prefillData = prefill,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.More.route)
                        }
                    }
                )
            }

            composable(Screen.RecurringFlows.route) {
                RecurringCashFlowScreen(
                    viewModel = recurringViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.More.route)
                        }
                    }
                )
            }

            composable(Screen.Loans.route) {
                LoansScreen(
                    viewModel = loansViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route)
                        }
                    },
                    onNavigateToCalculators = {
                        navController.navigate(Screen.Calculators.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.Insurance.route) {
                InsuranceScreen(
                    viewModel = insuranceViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route)
                        }
                    }
                )
            }

            composable(Screen.Reports.route) {
                ReportsScreen(
                    viewModel = reportsViewModel,
                    onSelectMonth = { wealth.month.value = java.time.YearMonth.parse(it) },
                    profileName = person?.name ?: "Household",
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.More.route)
                        }
                    }
                )
            }

            composable(Screen.Categories.route) {
                CategoriesScreen(
                    viewModel = categoriesViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.More.route)
                        }
                    }
                )
            }

            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.More.route)
                        }
                    }
                )
            }

            composable(Screen.CreditCards.route) {
                CreditCardsScreen(
                    viewModel = creditCardsViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route)
                        }
                    }
                )
            }

            composable(Screen.CashbackRefund.route) {
                CashbackRefundScreen(
                    viewModel = cashbackRefundViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route)
                        }
                    }
                )
            }

            composable(Screen.MoneyLent.route) {
                MoneyLentScreen(
                    viewModel = dashboardViewModel,
                    onNavigateBack = {
                        if (!navController.popBackStack()) {
                            navController.navigate(Screen.Dashboard.route)
                        }
                    }
                )
            }
        }
    }
    }
}

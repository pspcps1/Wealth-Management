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
    object Dashboard : Screen("dashboard", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard)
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

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    // ViewModels scoped to application
    val dashboardViewModel: DashboardViewModel = viewModel()
    val monthlyUpdateViewModel: MonthlyUpdateViewModel = viewModel()
    val portfolioViewModel: PortfolioViewModel = viewModel()
    val expensesViewModel: ExpensesViewModel = viewModel()
    val reportsViewModel: ReportsViewModel = viewModel()
    val categoriesViewModel: CategoriesViewModel = viewModel()
    val settingsViewModel: SettingsViewModel = viewModel()
    val recurringViewModel: RecurringCashFlowViewModel = viewModel()
    val loansViewModel: LoansViewModel = viewModel()
    val insuranceViewModel: InsuranceViewModel = viewModel()
    val creditCardsViewModel: CreditCardsViewModel = viewModel()
    val cashbackRefundViewModel: CashbackRefundViewModel = viewModel()
    val coroutineScope = rememberCoroutineScope()

    // Daily Auto-Backup: Prompt user on first run & trigger background daily backup
    var showAutoBackupPrompt by remember {
        mutableStateOf(
            !AutoBackupManager.isAutoBackupConfigured(context) ||
            (!AutoBackupManager.hasRequiredPermissions(context) && AutoBackupManager.isAutoBackupEnabled(context) && AutoBackupManager.getLastBackupTimestamp(context) == 0L)
        )
    }

    LaunchedEffect(isUnlocked) {
        if (isUnlocked && AutoBackupManager.isAutoBackupEnabled(context)) {
            withContext(Dispatchers.IO) {
                try {
                    val db = AppDatabase.getInstance(context)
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

    if (showAutoBackupPrompt && currentRoute == Screen.Settings.route) {
        AutoBackupPermissionPromptDialog(
            onDismiss = { showAutoBackupPrompt = false },
            onEnabled = {
                showAutoBackupPrompt = false
                settingsViewModel.setDailyAutoBackupEnabled(true)
                coroutineScope.launch {
                    try {
                        val db = AppDatabase.getInstance(context)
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

    val wealth: WealthViewModel = viewModel()
    val owner by wealth.owner.collectAsStateWithLifecycle()
    val month by wealth.month.collectAsStateWithLifecycle()
    val family by wealth.family.collectAsStateWithLifecycle()
    val person = family.people.find { it.id == owner }
    LifecycleResumeEffect(Unit) {
        wealth.resume()
        onPauseOrDispose { }
    }
    LaunchedEffect(owner, month) {
        portfolioViewModel.scopeTo(owner, month.toString())
        monthlyUpdateViewModel.scopeTo(owner, month.toString())
    }
    LaunchedEffect(currentRoute, month) {
        when (currentRoute) {
            Screen.Expenses.route -> expensesViewModel.selectSnapshot(month.toString())
            "analysis" -> dashboardViewModel.selectSnapshot(month.toString())
            Screen.Reports.route -> reportsViewModel.setPeriodB(month.toString())
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0.dp, 0.dp, 0.dp, 0.dp),
        bottomBar = {
            if (isMainTab || currentRoute == "analysis") {
                NavigationBar(containerColor = Color.White, tonalElevation = 0.dp) {
                    primaryBottomNavScreens.forEach { screen ->
                        val selected = currentRoute == screen.route
                        NavigationBarItem(
                            selected = selected,
                            modifier = Modifier.testTag("nav_item_${screen.route}"),
                            icon = { Icon(if (selected) screen.selectedIcon else screen.unselectedIcon, screen.title) },
                            label = { Text(screen.title, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = mint, selectedIconColor = green, selectedTextColor = green),
                            onClick = {
                                if (!selected) navController.navigate(screen.route) {
                                    popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Screen.Dashboard.route,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            composable(Screen.Dashboard.route) {
                WealthHome(wealth, portfolioViewModel,
                    entry = { navController.navigate(Screen.MonthlyUpdate.route) },
                    reports = { navController.navigate(Screen.Reports.route) },
                    detailed = { navController.navigate("analysis") })
            }
            composable("analysis") {
                DashboardScreen(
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
                    onNavigateToCalculators = {
                        navController.navigate(Screen.Calculators.route) {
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
                    onNavigateToCreditCards = {
                        navController.navigate(Screen.CreditCards.route) {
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
                    onImported = { id, date -> wealth.owner.value = id; wealth.month.value = java.time.YearMonth.parse(date) },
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
                    viewModel = expensesViewModel
                )
            }

            composable(Screen.More.route) {
                MoreScreen(
                    settingsViewModel = settingsViewModel,
                    onNavigateToCalculators = {
                        navController.navigate(Screen.Calculators.route) {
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
                    onNavigateToReports = {
                        navController.navigate(Screen.Reports.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToCategories = {
                        navController.navigate(Screen.Categories.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToSettings = {
                        navController.navigate(Screen.Settings.route) {
                            launchSingleTop = true
                        }
                    },
                    onNavigateToCreditCards = {
                        navController.navigate(Screen.CreditCards.route) {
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
                    portfolioViewModel = portfolioViewModel,
                    onNavigateToPortfolio = {
                        navController.navigate(Screen.Portfolio.route) {
                            launchSingleTop = true
                        }
                    }
                )
            }

            composable(Screen.Calculators.route) {
                CalculatorsScreen(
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

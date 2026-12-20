package com.chotodokan.app.ui.guide

import androidx.annotation.IdRes
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import com.chotodokan.app.R
import com.chotodokan.app.ui.backup.AutoBackupFragment
import com.chotodokan.app.ui.backup.BackupFragment
import com.chotodokan.app.ui.calculator.CalculatorFragment
import com.chotodokan.app.ui.calculator.CalculatorHistoryFragment
import com.chotodokan.app.ui.customer.CustomerDetailFragment
import com.chotodokan.app.ui.customer.CustomerFormFragment
import com.chotodokan.app.ui.customer.CustomerListFragment
import com.chotodokan.app.ui.customer.PaymentFragment
import com.chotodokan.app.ui.home.HomeFragment
import com.chotodokan.app.ui.invoice.InvoiceCancelFragment
import com.chotodokan.app.ui.invoice.InvoiceCustomerPickerFragment
import com.chotodokan.app.ui.invoice.InvoiceDetailFragment
import com.chotodokan.app.ui.invoice.InvoiceListFragment
import com.chotodokan.app.ui.invoice.InvoiceProductPickerFragment
import com.chotodokan.app.ui.invoice.NewInvoiceFragment
import com.chotodokan.app.ui.product.ProductFormFragment
import com.chotodokan.app.ui.product.ProductListFragment
import com.chotodokan.app.ui.report.ReportFragment
import com.chotodokan.app.ui.settings.PdfSettingsFragment
import com.chotodokan.app.ui.settings.SettingsFragment

/** One tip: the view it points at (on the screen, or the bottom tabs) and what it says. */
data class GuideStep(@IdRes val target: Int, @StringRes val text: Int)

/**
 * A screen's tips, shown one after the other the first time the screen opens while the tips are
 * on (A20). [key] remembers that they were shown. When [readyId] is set, the tips wait (a few
 * seconds at most) until that view shows, so they do not start while the screen is still loading.
 * Tips whose view is hidden (an empty list, a button that only shows sometimes) are left out.
 */
data class GuideTour(val key: String, val steps: List<GuideStep>, @IdRes val readyId: Int? = null)

/** Every screen's tips. The login screen has none: it has one job and its own hint. */
object GuideTours {

    fun forFragment(fragment: Fragment): GuideTour? = when (fragment) {
        is HomeFragment -> HOME
        // The সরানো (archived) lists share the screen; their tips would point at missing buttons.
        is ProductListFragment -> if (fragment.isArchivedList()) null else PRODUCTS
        is ProductFormFragment -> PRODUCT_FORM
        is CustomerListFragment -> if (fragment.isArchivedList()) null else CUSTOMERS
        is CustomerFormFragment -> CUSTOMER_FORM
        is CustomerDetailFragment -> CUSTOMER_DETAIL
        is PaymentFragment -> PAYMENT
        is InvoiceListFragment -> INVOICES
        is NewInvoiceFragment -> NEW_INVOICE
        is InvoiceProductPickerFragment -> PICK_PRODUCT
        is InvoiceCustomerPickerFragment -> PICK_CUSTOMER
        is InvoiceDetailFragment -> INVOICE_DETAIL
        is InvoiceCancelFragment -> INVOICE_CANCEL
        is ReportFragment -> REPORT
        is CalculatorFragment -> CALCULATOR
        is CalculatorHistoryFragment -> CALCULATOR_HISTORY
        is BackupFragment -> BACKUP
        is AutoBackupFragment -> AUTO_BACKUP
        is SettingsFragment -> SETTINGS
        is PdfSettingsFragment -> PDF_SETTINGS
        else -> null
    }

    private fun Fragment.isArchivedList() = arguments?.getBoolean("archived", false) == true

    val HOME = GuideTour(
        "home",
        listOf(
            GuideStep(R.id.newInvoiceButton, R.string.guide_home_new_invoice),
            GuideStep(R.id.chartCard, R.string.guide_home_week),
            GuideStep(R.id.todayCard, R.string.guide_home_today),
            GuideStep(R.id.bottomNav, R.string.guide_home_tabs),
            GuideStep(R.id.backupButton, R.string.guide_home_backup),
            GuideStep(R.id.settingsButton, R.string.guide_home_settings),
        ),
        readyId = R.id.cards,
    )

    val PRODUCTS = GuideTour(
        "products",
        listOf(
            GuideStep(R.id.newProductButton, R.string.guide_products_new),
            GuideStep(R.id.searchLayout, R.string.guide_products_search),
            GuideStep(R.id.productList, R.string.guide_products_list),
            GuideStep(R.id.showArchivedButton, R.string.guide_products_archived),
        ),
    )

    val PRODUCT_FORM = GuideTour(
        "product_form",
        listOf(
            GuideStep(R.id.voiceButton, R.string.guide_product_form_voice),
            GuideStep(R.id.takePhotoButton, R.string.guide_product_form_photo),
            GuideStep(R.id.salePriceLayout, R.string.guide_product_form_prices),
            GuideStep(R.id.unitGroup, R.string.guide_product_form_unit),
            GuideStep(R.id.saveButton, R.string.guide_save),
        ),
    )

    val CUSTOMERS = GuideTour(
        "customers",
        listOf(
            GuideStep(R.id.newCustomerButton, R.string.guide_customers_new),
            GuideStep(R.id.searchLayout, R.string.guide_customers_search),
            GuideStep(R.id.customerList, R.string.guide_customers_list),
        ),
    )

    val CUSTOMER_FORM = GuideTour(
        "customer_form",
        listOf(
            GuideStep(R.id.nameLayout, R.string.guide_customer_form_name),
            GuideStep(R.id.phoneLayout, R.string.guide_customer_form_phone),
            GuideStep(R.id.saveButton, R.string.guide_save),
        ),
    )

    val CUSTOMER_DETAIL = GuideTour(
        "customer_detail",
        listOf(
            GuideStep(R.id.detailList, R.string.guide_customer_detail_list),
            GuideStep(R.id.payButton, R.string.guide_customer_detail_pay),
            GuideStep(R.id.editButton, R.string.guide_customer_detail_edit),
        ),
    )

    val PAYMENT = GuideTour(
        "payment",
        listOf(
            GuideStep(R.id.amountLayout, R.string.guide_payment_amount),
            GuideStep(R.id.noteLayout, R.string.guide_payment_note),
            GuideStep(R.id.saveButton, R.string.guide_save),
        ),
    )

    val INVOICES = GuideTour(
        "invoices",
        listOf(
            GuideStep(R.id.newInvoiceButton, R.string.guide_invoices_new),
            GuideStep(R.id.filterGroup, R.string.guide_invoices_filter),
            GuideStep(R.id.invoiceList, R.string.guide_invoices_list),
        ),
    )

    val NEW_INVOICE = GuideTour(
        "new_invoice",
        listOf(
            GuideStep(R.id.chooseCustomerButton, R.string.guide_new_invoice_customer),
            GuideStep(R.id.addProductButton, R.string.guide_new_invoice_products),
            GuideStep(R.id.discountLayout, R.string.guide_new_invoice_discount),
            GuideStep(R.id.paidLayout, R.string.guide_new_invoice_paid),
            GuideStep(R.id.createButton, R.string.guide_new_invoice_create),
        ),
    )

    val PICK_PRODUCT = GuideTour(
        "pick_product",
        listOf(
            GuideStep(R.id.searchLayout, R.string.guide_pick_search),
            GuideStep(R.id.pickList, R.string.guide_pick_product_list),
        ),
    )

    val PICK_CUSTOMER = GuideTour(
        "pick_customer",
        listOf(
            GuideStep(R.id.searchLayout, R.string.guide_pick_search),
            GuideStep(R.id.walkInButton, R.string.guide_pick_walk_in),
            GuideStep(R.id.newCustomerButton, R.string.guide_pick_new_customer),
        ),
    )

    val INVOICE_DETAIL = GuideTour(
        "invoice_detail",
        listOf(
            GuideStep(R.id.shareButton, R.string.guide_invoice_detail_share),
            GuideStep(R.id.printButton, R.string.guide_invoice_detail_print),
            GuideStep(R.id.payButton, R.string.guide_invoice_detail_pay),
            GuideStep(R.id.cancelButton, R.string.guide_invoice_detail_cancel),
        ),
        readyId = R.id.pdfButtons,
    )

    val INVOICE_CANCEL = GuideTour(
        "invoice_cancel",
        listOf(
            GuideStep(R.id.reasonLayout, R.string.guide_invoice_cancel_reason),
            GuideStep(R.id.cancelButton, R.string.guide_invoice_cancel_button),
        ),
    )

    val REPORT = GuideTour(
        "report",
        listOf(
            GuideStep(R.id.periodGroup, R.string.guide_report_period),
            GuideStep(R.id.totalsTable, R.string.guide_report_totals),
        ),
    )

    val CALCULATOR = GuideTour(
        "calculator",
        listOf(
            GuideStep(R.id.keypad, R.string.guide_calculator_keypad),
            GuideStep(R.id.historyButton, R.string.guide_calculator_history),
        ),
    )

    val CALCULATOR_HISTORY = GuideTour(
        "calculator_history",
        listOf(
            GuideStep(R.id.historyList, R.string.guide_calculator_history_list),
            GuideStep(R.id.clearButton, R.string.guide_calculator_history_clear),
        ),
    )

    val BACKUP = GuideTour(
        "backup",
        listOf(
            GuideStep(R.id.takeBackupButton, R.string.guide_backup_take),
            GuideStep(R.id.autoBackupButton, R.string.guide_backup_auto),
            GuideStep(R.id.restoreButton, R.string.guide_backup_restore),
        ),
    )

    val AUTO_BACKUP = GuideTour(
        "auto_backup",
        listOf(
            GuideStep(R.id.autoTurnOnButton, R.string.guide_auto_backup_on),
            GuideStep(R.id.autoBackupNowButton, R.string.guide_auto_backup_now),
            GuideStep(R.id.autoSetupTitle, R.string.guide_auto_backup_setup),
        ),
    )

    val SETTINGS = GuideTour(
        "settings",
        listOf(
            GuideStep(R.id.shopNameLayout, R.string.guide_settings_shop),
            GuideStep(R.id.pdfSettingsButton, R.string.guide_settings_pdf),
            GuideStep(R.id.guideSwitch, R.string.guide_settings_tips),
        ),
    )

    val PDF_SETTINGS = GuideTour(
        "pdf_settings",
        listOf(
            GuideStep(R.id.paperGroup, R.string.guide_pdf_paper),
            GuideStep(R.id.customerPhoneSwitch, R.string.guide_pdf_show),
            GuideStep(R.id.sampleButton, R.string.guide_pdf_sample),
            GuideStep(R.id.saveButton, R.string.guide_save),
        ),
    )

    /** Every tour, for tests. */
    val ALL = listOf(
        HOME, PRODUCTS, PRODUCT_FORM, CUSTOMERS, CUSTOMER_FORM, CUSTOMER_DETAIL, PAYMENT, INVOICES,
        NEW_INVOICE, PICK_PRODUCT, PICK_CUSTOMER, INVOICE_DETAIL, INVOICE_CANCEL, REPORT, CALCULATOR,
        CALCULATOR_HISTORY, BACKUP, AUTO_BACKUP, SETTINGS, PDF_SETTINGS,
    )
}

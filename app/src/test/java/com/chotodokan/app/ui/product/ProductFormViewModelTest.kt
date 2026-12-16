package com.chotodokan.app.ui.product

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chotodokan.app.R
import com.chotodokan.app.data.countRows
import com.chotodokan.app.data.db.AppDatabase
import com.chotodokan.app.data.directInMemoryDatabase
import com.chotodokan.app.data.local.ImageImportResult
import com.chotodokan.app.data.local.ImageStore
import com.chotodokan.app.data.repository.ProductRepository
import com.chotodokan.app.data.value
import com.chotodokan.app.testutil.TestImages
import com.chotodokan.app.testutil.resetFileProviderCache
import com.chotodokan.app.ui.common.viewModelFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** The add / edit product form: validation, saving, archive and the photo lifecycle (ADR-08). */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [26, 35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProductFormViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val photoDir = File(context.filesDir, ImageStore.DIRECTORY)
    private val captureDir = File(context.cacheDir, ImageStore.CAPTURE_DIRECTORY)
    private val collectors = CoroutineScope(dispatcher + Job())
    private lateinit var db: AppDatabase
    private lateinit var images: ImageStore
    private lateinit var repository: ProductRepository
    private val store = ViewModelStore()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        resetFileProviderCache()
        db = directInMemoryDatabase()
        images = ImageStore(context, dispatcher)
        repository = ProductRepository(db.productDao(), images)
    }

    @After
    fun tearDown() {
        collectors.cancel()
        store.clear()
        db.close()
        Dispatchers.resetMain()
    }

    // --- helpers ---

    private class Form(val viewModel: ProductFormViewModel, val events: MutableList<ProductFormEvent>) {
        val state get() = viewModel.uiState.value
    }

    private fun open(productId: Long = 0L, handle: SavedStateHandle = handleFor(productId)): Form {
        val viewModel = ViewModelProvider(
            store,
            viewModelFactory { ProductFormViewModel(repository, images, handle) },
        )["form-${System.nanoTime()}", ProductFormViewModel::class.java]
        val events = mutableListOf<ProductFormEvent>()
        collectors.launch { viewModel.events.collect { events += it } }
        return Form(viewModel, events)
    }

    private fun handleFor(productId: Long) = SavedStateHandle(mapOf(ProductFormViewModel.ARG_PRODUCT_ID to productId))

    private fun savedPhoto(width: Int = 800, height: Int = 600): String = runBlocking {
        (images.importPhoto(TestImages.jpeg(context, width, height)) as ImageImportResult.Saved).fileName
    }

    private fun photoExists(name: String) = File(photoDir, name).exists()

    private fun addProduct(imageFile: String? = null): Long = runBlocking {
        repository.add("চায়ের কাপ", salePricePaisa = 12_000, costPricePaisa = 9_000, unit = "সেট", imageFile = imageFile).value()
    }

    private fun product(id: Long) = runBlocking { repository.getById(id)!! }

    // --- new product ---

    @Test
    fun newProduct_validInput_savesInPaisaAndCloses() {
        val form = open()
        form.viewModel.onUnitSelected("কেজি")

        form.viewModel.onSaveClicked(" চাল ", "৬৫.৫০", "60")

        val saved = product(1)
        assertEquals("চাল", saved.name)
        assertEquals(6_550, saved.salePricePaisa)
        assertEquals(6_000, saved.costPricePaisa)
        assertEquals("কেজি", saved.unit)
        assertNull(saved.imageFile)
        assertEquals(ProductFormEvent.Finished(R.string.product_saved), form.events.last())
        assertEquals("পণ্য সংরক্ষণ হয়েছে", context.getString(R.string.product_saved))
    }

    @Test
    fun newProduct_invalidInput_showsBengaliErrors_andSavesNothing() {
        val form = open()

        form.viewModel.onSaveClicked("  ", "১২.৩৪৫", "")

        assertEquals(R.string.product_error_name_empty, form.state.nameError)
        assertEquals(R.string.product_error_price_decimals, form.state.salePriceError)
        assertEquals(R.string.product_error_cost_empty, form.state.costPriceError)
        assertFalse(form.state.isSaving)
        assertEquals(0, db.countRows("products"))
        assertTrue(form.events.isEmpty())

        // Typing clears the errors again.
        form.viewModel.onNameEdited()
        form.viewModel.onPricesEdited("12", "")
        assertNull(form.state.nameError)
        assertNull(form.state.salePriceError)
        assertNull(form.state.costPriceError)
    }

    @Test
    fun salePriceBelowCost_showsWarning_butStillSaves() {
        val form = open()

        form.viewModel.onPricesEdited("50", "60")
        assertTrue(form.state.showBelowCostWarning)
        form.viewModel.onPricesEdited("70", "60")
        assertFalse(form.state.showBelowCostWarning)

        form.viewModel.onPricesEdited("50", "60")
        form.viewModel.onSaveClicked("কলম", "50", "60")
        assertEquals(5_000, product(1).salePricePaisa)
    }

    // --- existing product ---

    @Test
    fun existingProduct_fillsFieldsOnce_andSavesChanges() {
        val id = addProduct()
        val form = open(id)

        assertEquals(ProductFormEvent.FillFields("চায়ের কাপ", "১২০", "৯০"), form.events.single())
        assertFalse(form.state.isNew)
        assertFalse(form.state.isLoading)
        assertEquals("সেট", form.state.selectedUnit)

        form.viewModel.onSaveClicked("চায়ের কাপ", "১৩০", "৯০")

        assertEquals(13_000, product(id).salePricePaisa)
        assertEquals(ProductFormEvent.Finished(R.string.product_saved), form.events.last())
    }

    @Test
    fun unknownUnit_isKeptAsAChoice() {
        val id = runBlocking { repository.add("দড়ি", 1_000, 500, unit = "গজ").value() }
        val form = open(id)

        assertEquals("গজ", form.state.selectedUnit)
        assertTrue("গজ" in form.state.units)
    }

    @Test
    fun missingProduct_closesWithMessage() {
        val form = open(productId = 99)

        assertEquals(ProductFormEvent.Finished(R.string.product_not_found), form.events.single())
    }

    @Test
    fun archiveAndRestore() {
        val id = addProduct()
        val form = open(id)

        form.viewModel.onArchiveConfirmed()
        assertFalse(product(id).isActive)
        assertEquals(ProductFormEvent.Finished(R.string.product_archived), form.events.last())

        val again = open(id)
        assertTrue(again.state.isArchived)
        again.viewModel.onRestoreClicked()
        assertTrue(product(id).isActive)
        assertEquals(ProductFormEvent.Finished(R.string.product_restored), again.events.last())
    }

    // --- photos ---

    @Test
    fun galleryPhoto_isShownAndSavedWithProduct() {
        val form = open()

        form.viewModel.onGalleryPicked(TestImages.jpeg(context, 2000, 1500))

        val shown = form.state.photo as PhotoState.Shown
        assertTrue(shown.preview.width <= 2 * ProductFormViewModel.PREVIEW_EDGE_PX)
        assertFalse(form.state.isPhotoBusy)
        assertTrue(form.state.canRemovePhoto)

        form.viewModel.onSaveClicked("প্লেট", "80", "60")
        val file = product(1).imageFile
        assertNotNull(file)
        assertTrue(photoExists(file!!))
    }

    @Test
    fun galleryFileThatIsNotAPicture_showsMessage_andKeepsNoPhoto() {
        val form = open()

        form.viewModel.onGalleryPicked(TestImages.notAnImage(context))

        assertEquals(ProductFormEvent.ShowMessage(R.string.product_photo_failed), form.events.single())
        assertEquals(PhotoState.None, form.state.photo)
    }

    @Test
    fun replacingAnUnsavedPhoto_deletesIt() {
        val form = open()
        form.viewModel.onGalleryPicked(TestImages.jpeg(context, 400, 300))
        val first = photoDir.list()!!.single()

        form.viewModel.onGalleryPicked(TestImages.jpeg(context, 300, 400))

        assertFalse(photoExists(first))
        assertEquals(1, photoDir.list()!!.size)
    }

    @Test
    fun closingWithoutSaving_deletesNewPhoto_butKeepsSavedOne() {
        val saved = savedPhoto()
        val id = addProduct(imageFile = saved)
        val form = open(id)
        assertTrue(form.state.photo is PhotoState.Shown)

        form.viewModel.onGalleryPicked(TestImages.jpeg(context, 400, 300))
        val pending = photoDir.list()!!.single { it != saved }
        store.clear() // the form is closed (back pressed) without saving

        assertFalse(photoExists(pending))
        assertTrue(photoExists(saved))
        assertEquals(saved, product(id).imageFile)
    }

    @Test
    fun replacingSavedPhoto_deletesOldFileOnlyAfterSaving() {
        val old = savedPhoto()
        val id = addProduct(imageFile = old)
        val form = open(id)

        form.viewModel.onGalleryPicked(TestImages.jpeg(context, 400, 300))
        assertTrue("Old photo must stay until the form is saved", photoExists(old))

        form.viewModel.onSaveClicked("চায়ের কাপ", "১২০", "৯০")

        val new = product(id).imageFile!!
        assertTrue(new != old)
        assertFalse(photoExists(old))
        assertTrue(photoExists(new))
    }

    @Test
    fun removingPhoto_savesProductWithoutPhoto_andDeletesFile() {
        val old = savedPhoto()
        val id = addProduct(imageFile = old)
        val form = open(id)

        form.viewModel.onRemovePhotoClicked()
        assertEquals(PhotoState.None, form.state.photo)
        assertTrue(photoExists(old))

        form.viewModel.onSaveClicked("চায়ের কাপ", "১২০", "৯০")
        assertNull(product(id).imageFile)
        assertFalse(photoExists(old))
    }

    @Test
    fun photoFileDeletedByHand_showsMissing_andCanBeRemoved() {
        val old = savedPhoto()
        val id = addProduct(imageFile = old)
        assertTrue(File(photoDir, old).delete())

        val form = open(id)

        assertEquals(PhotoState.Missing, form.state.photo)
        assertTrue(form.state.canRemovePhoto)
        form.viewModel.onSaveClicked("চায়ের কাপ", "১২০", "৯০") // saving still works
        assertEquals(ProductFormEvent.Finished(R.string.product_saved), form.events.last())
    }

    @Test
    fun camera_writesToFileProviderUri_andPhotoIsImported() {
        val form = open()

        form.viewModel.onTakePhotoClicked()
        val launch = form.events.single() as ProductFormEvent.LaunchCamera
        assertEquals("content", launch.uri.scheme)
        assertEquals(ImageStore.authority(context), launch.uri.authority)

        // The camera app writes into the file behind the URI.
        TestImages.jpeg(context, 1600, 1200, into = captureDir.listFiles()!!.single())
        form.viewModel.onPhotoTaken(reportedSuccess = true)

        assertTrue(form.state.photo is PhotoState.Shown)
        assertEquals(1, photoDir.list()!!.size)
        assertEquals(0, captureDir.list()!!.size)
    }

    @Test
    fun cameraCancelled_withEmptyFile_showsNoMessage() {
        val form = open()
        form.viewModel.onTakePhotoClicked()
        form.events.clear()

        form.viewModel.onPhotoTaken(reportedSuccess = false)

        assertTrue(form.events.isEmpty())
        assertEquals(PhotoState.None, form.state.photo)
        assertFalse(form.state.isPhotoBusy)
    }

    @Test
    fun cameraReportedCancelled_butWroteAPhoto_photoIsKept() {
        val form = open()
        form.viewModel.onTakePhotoClicked()
        TestImages.jpeg(context, 640, 480, into = captureDir.listFiles()!!.single())

        form.viewModel.onPhotoTaken(reportedSuccess = false)

        assertTrue(form.state.photo is PhotoState.Shown)
    }

    @Test
    fun noCameraApp_showsMessage() {
        val form = open()
        form.viewModel.onTakePhotoClicked()
        form.events.clear()

        form.viewModel.onCameraUnavailable()

        assertEquals(ProductFormEvent.ShowMessage(R.string.product_camera_unavailable), form.events.single())
        assertEquals(0, captureDir.list()!!.size)
    }

    @Test
    fun recreatedAfterProcessDeath_keepsPhotoAndUnit_withoutRefillingFields() {
        val id = addProduct()
        val handle = handleFor(id)
        val first = open(id, handle)
        first.viewModel.onUnitSelected("ডজন")
        first.viewModel.onGalleryPicked(TestImages.jpeg(context, 400, 300))

        // A new ViewModel with the same saved state, as after the camera app pushed the app out.
        val second = open(id, handle)

        assertTrue(second.events.none { it is ProductFormEvent.FillFields })
        assertEquals("ডজন", second.state.selectedUnit)
        assertTrue(second.state.photo is PhotoState.Shown)
    }

    @Test
    fun pendingCameraUri_survivesRecreation() {
        val handle = handleFor(0)
        val first = open(handle = handle)
        first.viewModel.onTakePhotoClicked()
        TestImages.jpeg(context, 640, 480, into = captureDir.listFiles()!!.single())

        val second = open(handle = handle)
        second.viewModel.onPhotoTaken(reportedSuccess = true)

        assertTrue(second.state.photo is PhotoState.Shown)
    }
}

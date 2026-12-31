package org.videolan.vlc.gui

import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.databinding.DataBindingUtil
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.appbar.MaterialToolbar
import com.squareup.moshi.Json
import com.squareup.moshi.JsonAdapter
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import org.videolan.resources.AppContextProvider
import org.videolan.tools.Settings
import org.videolan.vlc.R
import org.videolan.vlc.databinding.LibraryItemBinding
import org.videolan.vlc.databinding.LicenseActivityBinding
import org.videolan.vlc.gui.dialogs.LicenseDialog
import org.videolan.vlc.gui.helpers.SelectorViewHolder

/**
 * Activity showing the different libraries used by VLC for Android and their licenses
 */
class LibrariesActivity : BaseActivity() {

    private lateinit var adapter: LibrariesAdapter
    private lateinit var model: LicenseModel

    internal lateinit var binding: LicenseActivityBinding
    override fun getSnackAnchorView(overAudioPlayer:Boolean) = if (Settings.showTvUi) findViewById<View>(android.R.id.content) else binding.root
    override fun forcedTheme(): Int? = if (Settings.showTvUi) R.style.Theme_CineVault_Tv else null
    override val displayTitle = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = DataBindingUtil.setContentView(this, R.layout.license_activity)
        if (Settings.showTvUi) {
            binding.licenses.applyTvDocumentList()
            setTvDocumentContent(R.string.libraries, binding.coordinator.tvDocumentBody(binding.licenses))
        } else {
            val toolbar = findViewById<MaterialToolbar>(R.id.main_toolbar)
            setSupportActionBar(toolbar)
            supportActionBar!!.setDisplayHomeAsUpEnabled(true)
            supportActionBar?.setHomeAsUpIndicator(R.drawable.ic_close_up)
            title = getString(R.string.libraries)
        }

        binding.licenses.layoutManager = LinearLayoutManager(this)
        adapter = LibrariesAdapter {
            LicenseDialog.newInstance(it).show(supportFragmentManager, "LicenseDialog")
        }
        binding.licenses.adapter = adapter

        model = ViewModelProvider(this)[LicenseModel::class.java]
        model.licenses.observe(this, Observer {
            adapter.update(it)
        })
        lifecycleScope.launchWhenStarted { model.refresh() }

    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        when(item.itemId) {
            android.R.id.home -> finish()
        }
        return super.onOptionsItemSelected(item)
    }

}

class LibrariesAdapter(private val itemClickHandler: (license: LibraryWithLicense) -> Unit) : DiffUtilAdapter<LibraryWithLicense, LibrariesAdapter.ViewHolder>() {
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = LibraryItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        if (Settings.showTvUi) {
            binding.root.applyTvModalListRow()
            binding.root.isFocusable = true
            binding.title.textSize = 18f
            binding.textView3.applyTvModalBody()
            binding.textView31.applyTvModalBody()
        }
        return ViewHolder(binding)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.binding.library = dataset[position]
    }

    override fun getItemCount() = dataset.size

    inner class ViewHolder(vdb: LibraryItemBinding) : SelectorViewHolder<LibraryItemBinding>(vdb) {
        init {
            vdb.root.setOnClickListener { dataset.getOrNull(bindingAdapterPosition)?.let(itemClickHandler) }
        }
    }
}

class LicenseModel : ViewModel() {

    /**
     * Load libraries the json asset file
     */
    suspend fun refresh() {
        val parsedLicenses = withContext(Dispatchers.IO) {
            val jsonData = AppContextProvider.appResources.openRawResource(R.raw.libraries).bufferedReader().use {
                it.readText()
            }

            val moshi = Moshi.Builder().build()

            val jsonAdapter: JsonAdapter<Licenses> = moshi.adapter(Licenses::class.java)

            val rawLibraries = jsonAdapter.fromJson(jsonData)!!
            mutableListOf<LibraryWithLicense>().apply {
                rawLibraries.libraries.forEach { library ->
                    rawLibraries.licenses.forEach {
                        if (it.id == library.license) {
                            add(LibraryWithLicense(library.title, library.copyright, it.name, it.description, it.link))
                        }
                    }

                }
            }
        }
        licenses.value = parsedLicenses
    }

    val licenses = MutableLiveData<List<LibraryWithLicense>>()
}

data class Licenses(
        @Json(name = "libraries")
        val libraries: List<Library>,
        @Json(name = "licenses")
        val licenses: List<License>
)

data class License(
        @Json(name = "description")
        val description: String,
        @Json(name = "id")
        val id: String,
        @Json(name = "link")
        val link: String,
        @Json(name = "name")
        val name: String
)

data class Library(
        @Json(name = "copyright")
        val copyright: String,
        @Json(name = "license")
        val license: String,
        @Json(name = "title")
        val title: String
)

@Parcelize
data class LibraryWithLicense(
        val title: String,
        val copyright: String,
        val licenseTitle: String,
        val licenseDescription: String,
        val licenseLink: String
) : Parcelable

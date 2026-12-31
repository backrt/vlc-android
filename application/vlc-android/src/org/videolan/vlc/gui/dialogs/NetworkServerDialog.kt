package org.videolan.vlc.gui.dialogs

import android.content.DialogInterface
import android.net.Uri
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import androidx.core.net.toUri
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.launch
import org.videolan.medialibrary.interfaces.media.MediaWrapper
import org.videolan.tools.AppScope
import org.videolan.vlc.R
import org.videolan.vlc.gui.tv.glass.TvFrostedGlass
import org.videolan.vlc.gui.DialogActivity
import org.videolan.vlc.gui.MainActivity
import org.videolan.vlc.gui.TvModalAction
import org.videolan.vlc.gui.addTvModalSection
import org.videolan.vlc.gui.applyTvModalBody
import org.videolan.vlc.gui.applyTvModalButton
import org.videolan.vlc.gui.insetTvActionBar
import org.videolan.vlc.gui.showTvModalChoice
import org.videolan.vlc.gui.styleTvModalControls
import org.videolan.vlc.gui.tvModalActions
import org.videolan.vlc.gui.tvModalButton
import org.videolan.vlc.gui.tvModalColumn
import org.videolan.vlc.gui.tvModalScroll
import org.videolan.vlc.gui.tvModalTitle
import org.videolan.vlc.gui.view.drawerPx
import org.videolan.vlc.gui.helpers.UiTools.showPinIfNeeded
import org.videolan.vlc.repository.BrowserFavRepository
import java.util.Locale

class NetworkServerDialog : VLCBottomSheetDialogFragment(), AdapterView.OnItemSelectedListener, TextWatcher, View.OnClickListener {

    private lateinit var browserFavRepository: BrowserFavRepository

    private lateinit var protocols: Array<String>
    private lateinit var editAddressLayout: TextInputLayout
    private lateinit var editAddress: EditText
    private lateinit var editPort: EditText
    private lateinit var editFolder: EditText
    private lateinit var editUsername: TextInputLayout
    private lateinit var editServername: EditText
    private lateinit var spinnerProtocol: Spinner
    private lateinit var protocolButton: Button
    private lateinit var tvPortField: TextInputLayout
    private lateinit var url: TextView
    private lateinit var portTitle: TextView
    private lateinit var cancel: Button
    private lateinit var save: Button
    private lateinit var networkUri: Uri
    private lateinit var networkName: String

    private var selectedProtocolPosition = AdapterView.INVALID_POSITION

    override fun onDismiss(dialog: DialogInterface) {
        super.onDismiss(dialog)
        (activity as? MainActivity)?.forceRefresh()
    }

    override val tvModalWidth = 720

    override fun getDefaultState(): Int = BottomSheetBehavior.STATE_EXPANDED

    override fun needToManageOrientation(): Boolean = false

    override fun initialFocusedView(): View = if (useTvModal) protocolButton else spinnerProtocol

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch { if (requireActivity().showPinIfNeeded()) dismiss() }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?,
                              savedInstanceState: Bundle?): View? {

        if (!::browserFavRepository.isInitialized) browserFavRepository = BrowserFavRepository.getInstance(requireActivity())
        val v = inflater.inflate(R.layout.network_server_dialog, container, false)

        editAddressLayout = v.findViewById(R.id.server_domain)
        editAddress = editAddressLayout.editText!!
        editFolder = (v.findViewById<View>(R.id.server_folder) as TextInputLayout).editText!!
        editUsername = (v.findViewById<View>(R.id.server_username) as TextInputLayout)
        editServername = (v.findViewById<View>(R.id.server_name) as TextInputLayout).editText!!
        spinnerProtocol = v.findViewById(R.id.server_protocol)
        editPort = v.findViewById(R.id.server_port)
        url = v.findViewById(R.id.server_url)
        save = v.findViewById(R.id.server_save)
        cancel = v.findViewById(R.id.server_cancel)
        portTitle = v.findViewById(R.id.server_port_text)

        return if (useTvModal) createTvForm(v) else v
    }

    private fun createTvForm(shared: View): View {
        val context = shared.context
        val folder = shared.findViewById<TextInputLayout>(R.id.server_folder)
        val serverName = shared.findViewById<TextInputLayout>(R.id.server_name)
        listOf(editAddressLayout, editUsername, folder, serverName, editPort, url, cancel, save).forEach {
            (it.parent as ViewGroup).removeView(it)
        }
        protocolButton = context.tvModalButton(R.string.tv_server_protocol) {
            requireActivity().showTvModalChoice(
                getText(R.string.tv_server_protocol), protocols.toList(), selectedProtocolPosition, protocolButton,
            ) { position ->
                if (position != selectedProtocolPosition) configureProtocol(position)
            }
        }.apply { id = R.id.server_protocol }
        tvPortField = TextInputLayout(context).apply {
            hint = getText(R.string.server_port).trimEnd(':', ' ')
            // TextInputLayout also uses these params for its internal FrameLayout child.
            addView(editPort, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        url.applyTvModalBody()
        url.background = TvFrostedGlass.drawable(context)
        val inset = context.drawerPx(12)
        url.setPadding(inset, inset, inset, inset)
        return context.tvModalColumn().apply {
            addTvModalSection(context.tvModalTitle(getText(R.string.server_add_title)))
            addTvModalSection(url, 10)
            addTvModalSection(LinearLayout(context).apply {
                gravity = android.view.Gravity.CENTER_VERTICAL
                insetTvActionBar()
                addView(protocolButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 2f))
                addView(tvPortField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = context.drawerPx(10)
                })
            }, 10)
            addTvModalSection(editAddressLayout, 8)
            addTvModalSection(editUsername, 8)
            addTvModalSection(folder, 8)
            addTvModalSection(serverName, 8)
            addTvModalSection(context.tvModalActions(cancel, save), 14)
            styleTvModalControls()
            save.applyTvModalButton(TvModalAction.PRIMARY)
        }.tvModalScroll()
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        protocols = resources.getStringArray(R.array.server_protocols)
        val existingScheme = if (::networkUri.isInitialized) networkUri.scheme?.uppercase(Locale.ROOT) else null
        if (existingScheme != null && existingScheme !in protocols) protocols += existingScheme
        if (!useTvModal) spinnerProtocol.adapter = ArrayAdapter(view.context, R.layout.dropdown_item, protocols)

        if (::networkUri.isInitialized) {
            editAddress.setText(networkUri.host)
            if (!networkUri.userInfo.isNullOrEmpty())
                editUsername.editText!!.setText(networkUri.userInfo)
            if (!networkUri.path.isNullOrEmpty())
                editFolder.setText(networkUri.path)
            if (!networkName.isEmpty())
                editServername.setText(networkName)
        }
        val position = protocols.indexOf(existingScheme).coerceAtLeast(0)
        if (!useTvModal) spinnerProtocol.setSelection(position)
        val port = if (::networkUri.isInitialized) networkUri.port.takeIf { it != -1 } else null
        configureProtocol(position, port)
        if (!useTvModal) spinnerProtocol.onItemSelectedListener = this
        save.setOnClickListener(this)
        cancel.setOnClickListener(this)

        editPort.addTextChangedListener(this)
        editAddress.addTextChangedListener(this)
        editFolder.addTextChangedListener(this)
        editUsername.editText!!.addTextChangedListener(this)

        updateUrl()

    }

    private fun saveServer() {
        val name = if (editServername.text.toString().isEmpty())
            editAddress.text.toString()
        else
            editServername.text.toString()
        val uri = url.text.toString().toUri()
        AppScope.launch {
            if (::networkUri.isInitialized) browserFavRepository.deleteBrowserFav(networkUri)
            browserFavRepository.addNetworkFavItem(uri, name, null)
            dismiss()
        }
    }

    private fun updateUrl() {
        val sb = StringBuilder()
        val protocol = protocols[selectedProtocolPosition]
        sb.append(protocol.lowercase(Locale.ROOT))
                .append("://")
        if (editUsername.isEnabled && !editUsername.editText!!.text.isNullOrEmpty()) {
            sb.append(editUsername.editText!!.text).append('@')
        }
        sb.append(editAddress.text)
        if (editPort.isEnabled && includeNetworkServerPort(protocol, editPort.text.toString())) {
            sb.append(':').append(editPort.text)
        }
        if (editFolder.isEnabled && !editFolder.text.isNullOrEmpty()) {
            if (!editFolder.text.toString().startsWith("/"))
                sb.append('/')
            sb.append(editFolder.text)
        }
        url.text = sb.toString()
        save.isEnabled = editAddress.text.toString().isNotEmpty()
    }

    override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
        if (position in protocols.indices && position != selectedProtocolPosition) configureProtocol(position)
    }

    private fun configureProtocol(position: Int, explicitPort: Int? = null) {
        selectedProtocolPosition = position
        val protocol = protocols[position]
        var portEnabled = true
        var userEnabled = true
        var addressHint = R.string.server_domain_hint
        when (protocol) {
            "SMB" -> {
                addressHint = R.string.server_share_hint
                userEnabled = false
            }
            "NFS" -> {
                addressHint = R.string.server_share_hint
                userEnabled = false
                portEnabled = false
            }
        }
        editAddressLayout.hint = getString(addressHint)
        if (useTvModal) {
            protocolButton.text = getString(R.string.tv_server_protocol_value, protocol)
            tvPortField.visibility = if (portEnabled) View.VISIBLE else View.GONE
        } else {
            portTitle.visibility = if (portEnabled) View.VISIBLE else View.INVISIBLE
        }
        editPort.visibility = if (portEnabled) View.VISIBLE else View.INVISIBLE
        editPort.isEnabled = portEnabled
        editPort.setText((explicitPort ?: defaultNetworkServerPort(protocol))?.toString().orEmpty())
        editUsername.visibility = if (userEnabled) View.VISIBLE else View.GONE
        editUsername.isEnabled = userEnabled
        updateUrl()
    }

    override fun onNothingSelected(parent: AdapterView<*>) {}

    override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

    override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
        if (editUsername.hasFocus() && protocols.getOrNull(selectedProtocolPosition) == "SFTP") {
            editFolder.removeTextChangedListener(this)
            editFolder.setText("/home/" + editUsername.editText!!.text.toString())
            editFolder.addTextChangedListener(this)
        }
        updateUrl()
    }

    override fun afterTextChanged(s: Editable) {}

    override fun onClick(v: View) {
        when (v.id) {
            R.id.server_save -> {
                saveServer()
            }
            R.id.server_cancel -> dismiss()
        }
    }

    fun setServer(mw: MediaWrapper) {
        networkUri = mw.uri
        networkName = mw.title
    }

    override fun onDestroy() {
        super.onDestroy()
        val activity = activity
        if (activity is DialogActivity) activity.finish()
    }
}

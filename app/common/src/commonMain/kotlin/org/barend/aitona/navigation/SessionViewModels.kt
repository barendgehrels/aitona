package org.barend.aitona.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * The view models of one session, apart from the app's: when the user logs out, or another one
 * logs in, they are cleared, with the tree, the images and the running loads of the one before.
 * Kept in a view model itself, so that they outlive a rotation on Android.
 */
class SessionViewModelStores : ViewModel() {
    private var key: String? = null
    private var store = ViewModelStore()

    /** The store of session [key]; the one of another session is cleared */
    fun storeOf(key: String): ViewModelStore {
        if (key != this.key) {
            store.clear()
            store = ViewModelStore()
            this.key = key
        }
        return store
    }

    override fun onCleared() = store.clear()
}

/** [content] with the view models of session [key] (the user's email; empty when logged out) */
@Composable
fun SessionViewModels(key: String, content: @Composable () -> Unit) {
    val stores = viewModel { SessionViewModelStores() }
    val owner = remember(stores, key) {
        val store = stores.storeOf(key)
        object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }
    CompositionLocalProvider(LocalViewModelStoreOwner provides owner, content = content)
}

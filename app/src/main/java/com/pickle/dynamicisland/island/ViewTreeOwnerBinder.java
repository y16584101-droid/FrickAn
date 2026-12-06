package com.pickle.dynamicisland.island;

import android.view.View;

import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.ViewModelStoreOwner;
import androidx.lifecycle.ViewTreeLifecycleOwner;
import androidx.lifecycle.ViewTreeViewModelStoreOwner;
import androidx.savedstate.SavedStateRegistryOwner;
import androidx.savedstate.ViewTreeSavedStateRegistryOwner;

/**
 * Binds the ComposeView to the lifecycle / view-model / saved-state owners that a Service-hosted
 * Compose UI needs. Kept in Java because the ViewTree owner objects in this dependency set are only
 * addressable from Java, not from Kotlin.
 */
public final class ViewTreeOwnerBinder {

    private ViewTreeOwnerBinder() {
    }

    public static void bind(
            View view,
            LifecycleOwner lifecycleOwner,
            ViewModelStoreOwner viewModelStoreOwner,
            SavedStateRegistryOwner savedStateRegistryOwner
    ) {
        ViewTreeLifecycleOwner.set(view, lifecycleOwner);
        ViewTreeViewModelStoreOwner.set(view, viewModelStoreOwner);
        ViewTreeSavedStateRegistryOwner.set(view, savedStateRegistryOwner);
    }
}

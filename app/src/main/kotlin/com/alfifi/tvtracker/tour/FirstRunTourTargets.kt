package com.alfifi.tvtracker.tour

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/**
 * The showcase modifiers for the two targets that live inside the Explore destination.
 *
 * `Modifier.showcase` only resolves inside the showcase layout's content lambda, but the Nav3
 * entry provider is built outside it — so the shell builds these modifiers there, publishes them
 * through this holder from a `SideEffect`, and the Explore entry reads them during composition.
 * The holder outlives the layout like the back stacks above it; an empty holder simply means no
 * highlight until the layout's first pass publishes the real modifiers.
 */
internal class FirstRunTourTargets {
    var searchAction: Modifier by mutableStateOf(Modifier)
    var kindSwitch: Modifier by mutableStateOf(Modifier)
}

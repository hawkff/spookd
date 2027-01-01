/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.os.Bundle;
import android.preference.Preference;
import android.preference.PreferenceFragment;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListAdapter;
import android.widget.ListView;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.RequiresApi;

import java.util.Map;
import java.util.List;
import java.util.HashMap;
import java.util.WeakHashMap;

import app.morphe.extension.crimera.legacydownloader.StorageUtils;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.instagram.patches.devFlags.RecommendedFlags;
import app.morphe.extension.instagram.patches.BrowserLists;
import app.morphe.extension.instagram.patches.focusLock.ReelsScrollLockDialogs;
import app.morphe.extension.instagram.patches.devFlags.Flag;
import app.morphe.extension.instagram.settings.preference.screens.RecommendedFlagsScreen;
import app.morphe.extension.instagram.settings.preference.widgets.RecommendedFlagPreference;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.ScreenBuilder;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramSearchStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SearchResultPreference;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.instagram.settings.preference.widgets.SwitchPref;
import app.morphe.extension.instagram.theme.MaterialYouTheme;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.instagram.utils.ActivityCallbacks;

public final class SettingsActivity {

    private SettingsActivity() {
    }

    private static final int FRAGMENT_CONTAINER_ID = 1001;
    private static final String STATE_FRAGMENT_NAME = "spookd_settings_fragment_name";
    private static final String STATE_FRAGMENT_STATE = "spookd_settings_fragment_state";
    private static final String STATE_DISPLAY_TITLE = "spookd_settings_display_title";
    private static final String STATE_SEARCH_QUERY = "spookd_settings_search_query";
    private static final String STATE_SEARCH_MODE = "spookd_settings_search_mode";
    private static final String STATE_TARGET_PREFERENCE_KEY = "spookd_settings_target_preference_key";

    private static final Map<Activity, Controller> sControllers = new WeakHashMap<>();

    static Controller getController(Activity activity) {
        return activity == null ? null : sControllers.get(activity);
    }

    @SuppressLint("ResourceType")
    public static void setupOnActivity(Activity activity, Bundle savedInstanceState) {
        Controller controller = new Controller(activity);
        sControllers.put(activity, controller);
        controller.setup(savedInstanceState);

        if (activity != null && activity.getApplication() != null) {
            activity.getApplication().registerActivityLifecycleCallbacks(new ActivityCallbacks() {
                @Override
                public void onActivityResumed(Activity a) {
                    if (a == activity) {
                        controller.onResume();
                    }
                }
                @Override
                public void onActivityPaused(Activity a) {
                    if (a == activity) {
                        controller.onPause();
                    }
                }
                @Override
                public void onActivitySaveInstanceState(Activity a, Bundle b) {
                    if (a == activity) {
                        controller.onSaveInstanceState(b);
                    }
                }
                @Override
                public void onActivityDestroyed(Activity a) {
                    if (a == activity) {
                        a.getApplication().unregisterActivityLifecycleCallbacks(this);
                        sControllers.remove(activity);
                        controller.onDestroy();
                    }
                }
            });
        }
    }

    /** Main thread: a setup that ran after the activity resumed missed that resume, so its init runs now. */
    static void onResumedAfterSetup(Activity activity) {
        Controller controller = getController(activity);
        if (controller != null) controller.onResume();
    }

    public static boolean handleBackPressed(Activity activity) {
        Controller controller = getController(activity);
        return controller != null && controller.handleBack();
    }

    public static class Controller {
        private final Activity activity;
        private FrameLayout root;
        private FrameLayout chromeOverlay;
        private LinearLayout toolbar;
        private FrameLayout contentFrame;
        private LinearLayout customContainer;
        private TextView titleTextView;
        private ImageView backButton;
        private View noResultsOverlay;
        private SettingsFragment rootFragment;
        private SettingsSearchController searchController;
        private boolean refreshSearchIndexOnResume;
        private final Runnable recommendedFlagsChanged = this::refreshSearchIndex;
        private String fragmentName;
        private String displayTitle;
        private String targetPreferenceKey;
        private String restoredSearchQuery = "";
        private boolean restoredSearchMode;
        private boolean rootSettings;
        // An OnBackInvokedCallback, which exists from Android 13.
        private Object searchBackCallback;

        public Controller(Activity activity) {
            this.activity = activity;
        }

        @SuppressLint("ResourceType")
        public void setup(Bundle savedInstanceState) {
            Bundle intentExtras = activity.getIntent() == null ? null : activity.getIntent().getExtras();
            String requestedFragmentName = intentExtras == null
                    ? null
                    : intentExtras.getString(Constants.SPOOKD_FRAGMENT_NAME);
            String requestedTitle = intentExtras == null
                    ? null
                    : intentExtras.getString(Constants.SPOOKD_FRAGMENT_TITLE);
            targetPreferenceKey = intentExtras == null
                    ? null
                    : intentExtras.getString(Constants.SPOOKD_SEARCH_TARGET_PREFERENCE_KEY);

            if (savedInstanceState != null) {
                requestedFragmentName = savedInstanceState.getString(STATE_FRAGMENT_NAME, requestedFragmentName);
                displayTitle = savedInstanceState.getString(STATE_DISPLAY_TITLE);
                restoredSearchQuery = savedInstanceState.getString(STATE_SEARCH_QUERY, "");
                restoredSearchMode = savedInstanceState.getBoolean(STATE_SEARCH_MODE, false);
                targetPreferenceKey = savedInstanceState.getString(
                        STATE_TARGET_PREFERENCE_KEY,
                        targetPreferenceKey
                );
            }

            if (displayTitle == null || displayTitle.isEmpty()) {
                displayTitle = str(requestedTitle);
            }
            if (displayTitle == null || displayTitle.isEmpty()) {
                displayTitle = str("spookd_title_settings");
            }

            rootSettings = requestedFragmentName == null
                    || Constants.SPOOKD_FRAGMENT_SETTINGS.equals(requestedFragmentName);
            fragmentName = requestedFragmentName == null
                    ? Constants.SPOOKD_FRAGMENT_SETTINGS
                    : requestedFragmentName;
            createLayout(displayTitle);

            if (activity instanceof androidx.activity.ComponentActivity) {
                try {
                    ((androidx.activity.ComponentActivity) activity).getOnBackPressedDispatcher().addCallback(
                            (androidx.lifecycle.LifecycleOwner) activity,
                            new androidx.activity.OnBackPressedCallback(true) {
                                @Override
                                public void handleOnBackPressed() {
                                    if (handleBack()) return;
                                    remove();
                                    activity.finish();
                                }
                            }
                    );
                } catch (Throwable ignored) {
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                try {
                    Api33BackHelper.register(activity, () -> {
                        if (!handleBack()) activity.finish();
                    });
                } catch (Throwable ignored) {
                }
            }

            SettingsFragment fragment = null;
            if (savedInstanceState != null) {
                android.app.Fragment restoredFragment = activity.getFragmentManager()
                        .findFragmentById(FRAGMENT_CONTAINER_ID);
                if (restoredFragment instanceof SettingsFragment) {
                    fragment = (SettingsFragment) restoredFragment;
                    fragment.updateNavigationArguments(fragmentName, targetPreferenceKey);
                }
            }

            if (fragment == null && activity.getFragmentManager().findFragmentById(FRAGMENT_CONTAINER_ID) == null) {
                fragment = new SettingsFragment();
                fragment.setArguments(createFragmentArguments());
                if (savedInstanceState != null) {
                    fragment.setInitialSavedState(savedInstanceState.getParcelable(STATE_FRAGMENT_STATE));
                }
                activity.getFragmentManager().beginTransaction()
                        .replace(FRAGMENT_CONTAINER_ID, fragment)
                        .commit();
            }
        }

        private Bundle createFragmentArguments() {
            Bundle arguments = new Bundle();
            arguments.putString(Constants.SPOOKD_FRAGMENT_NAME, fragmentName);
            arguments.putString(Constants.SPOOKD_FRAGMENT_TITLE, displayTitle);
            if (targetPreferenceKey != null && !targetPreferenceKey.isEmpty()) {
                arguments.putString(
                        Constants.SPOOKD_SEARCH_TARGET_PREFERENCE_KEY,
                        targetPreferenceKey
                );
            }
            return arguments;
        }

        @SuppressLint("ResourceType")
        private void createLayout(String displayTitle) {
            root = new FrameLayout(activity);
            root.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());

            LinearLayout page = new LinearLayout(activity);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
            root.addView(page, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));

            InstagramPreferenceStyle.applySystemBarStyle(activity);

            // ---------- Toolbar ----------
            toolbar = new LinearLayout(activity);
            toolbar.setOrientation(LinearLayout.HORIZONTAL);
            toolbar.setGravity(android.view.Gravity.CENTER_VERTICAL);
            toolbar.setLayoutDirection(View.LAYOUT_DIRECTION_LOCALE);
            toolbar.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());

            int toolbarPadding = InstagramPreferenceStyle.dp(activity, SpookdType.SPACE_M);
            toolbar.setPadding(toolbarPadding, 0, toolbarPadding, 0);

            int iconSize = InstagramPreferenceStyle.dp(activity, SpookdType.MIN_TOUCH);
            int toolbarHeight = InstagramPreferenceStyle.dp(activity, SpookdType.TOOLBAR_HEIGHT);

            View backSpacer = new View(activity);
            LinearLayout.LayoutParams backParams = new LinearLayout.LayoutParams(iconSize, iconSize);
            backParams.gravity = android.view.Gravity.CENTER_VERTICAL;
            backSpacer.setLayoutParams(backParams);

            titleTextView = new TextView(activity);
            titleTextView.setText(displayTitle); // Dynamically bound from intent data
            InstagramPreferenceStyle.applyToolbarTitle(titleTextView);
            titleTextView.setTextDirection(View.TEXT_DIRECTION_LOCALE);
            titleTextView.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
            LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1.0f
            );
            titleParams.gravity = android.view.Gravity.CENTER_VERTICAL;
            titleParams.setMarginStart(InstagramPreferenceStyle.dp(activity, SpookdType.SPACE_M));
            titleTextView.setLayoutParams(titleParams);
            titleTextView.setTextColor(InstagramPreferenceStyle.primaryTextColor());

            toolbar.addView(backSpacer);
            toolbar.addView(titleTextView);

            customContainer = new LinearLayout(activity);
            customContainer.setOrientation(LinearLayout.VERTICAL);
            customContainer.setBackgroundColor(Color.TRANSPARENT);

            page.addView(toolbar, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, toolbarHeight));
            page.addView(customContainer, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

            // ---------- Content ----------
            contentFrame = new FrameLayout(activity);
            contentFrame.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());

            FrameLayout fragmentContainer = new PreferenceListContainer(activity);
            fragmentContainer.setId(FRAGMENT_CONTAINER_ID);
            fragmentContainer.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
            contentFrame.addView(fragmentContainer, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));

            noResultsOverlay = InstagramSearchStyle.createNoResultsView(activity);
            noResultsOverlay.setVisibility(View.GONE);
            contentFrame.addView(noResultsOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));

            page.addView(contentFrame, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
            ));

            chromeOverlay = new FrameLayout(activity);
            root.addView(chromeOverlay, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
            ));

            backButton = new ImageView(activity);
            InstagramUi.setThemedIcon(backButton, InstagramUi.DRAWABLE_ARROW_BACK);
            backButton.setScaleType(ImageView.ScaleType.CENTER);
            backButton.setPaddingRelative(
                    0,
                    0,
                    InstagramPreferenceStyle.dp(activity, SpookdType.SPACE_L),
                    0
            );
            backButton.setOnClickListener(view -> {
                if (!handleBack()) activity.finish();
            });
            FrameLayout.LayoutParams overlayBackParams = new FrameLayout.LayoutParams(
                    iconSize,
                    iconSize
            );
            overlayBackParams.gravity = android.view.Gravity.START | android.view.Gravity.TOP;
            overlayBackParams.setMarginStart(toolbarPadding);
            overlayBackParams.topMargin = (toolbarHeight - iconSize) / 2;
            chromeOverlay.addView(backButton, overlayBackParams);

            root.setOnApplyWindowInsetsListener((v, insets) -> {
                int topInset = insets.getSystemWindowInsetTop();
                int bottomInset = insets.getSystemWindowInsetBottom();

                v.setPadding(0, topInset, 0, 0);

                contentFrame.setPadding(
                        contentFrame.getPaddingLeft(),
                        contentFrame.getPaddingTop(),
                        contentFrame.getPaddingRight(),
                        bottomInset
                );

                return insets;
            });

            activity.setContentView(root);
        }

        void onRootFragmentReady(
                SettingsFragment fragment,
                PreferenceScreen rootScreen
        ) {
            rootFragment = fragment;
            if ((!rootSettings && !Constants.SPOOKD_FRAGMENT_REC_FLAGS.equals(fragmentName)) || searchController != null) {
                return;
            }

            searchController = new SettingsSearchController(
                    activity,
                    createSearchIndex(fragment, rootScreen),
                    new SettingsSearchController.Listener() {
                        @Override
                        public void onSearchStateChanged(SettingsSearchController.State state) {
                            if (rootFragment != null) {
                                rootFragment.renderSearchState(state);
                            }
                            noResultsOverlay.setVisibility(
                                    state.noResults ? View.VISIBLE : View.GONE
                            );
                        }

                        @Override
                        public void onSearchChromeChanged(boolean inToolbar) {
                            applySearchChromeState(inToolbar);
                        }
                    }
            );
            searchController.attach(chromeOverlay);
            fragment.searchEntryView = searchController.createSearchEntryView();
            chromeOverlay.bringChildToFront(backButton);
            searchController.restore(restoredSearchQuery, restoredSearchMode);
        }

        private SettingsSearchIndex createSearchIndex(
                SettingsFragment fragment,
                PreferenceScreen rootScreen
        ) {
            RecommendedFlags.Snapshot snapshot = RecommendedFlags.getSnapshot(false);
            if (RecommendedFlagsScreen.isFlagsScreen(fragmentName)) {
                return fragment.indexFlags(snapshot.flags);
            }
            final PreferenceManager preferenceManager = fragment.getPreferenceManager();
            final Context context = fragment.getActivity();
            return SettingsSearchIndex.create(
                    rootScreen,
                    new SettingsSearchIndex.ScreenFactory() {
                        @Override
                        public PreferenceScreen build(String fragmentName) {
                            String previousSharedPreferencesName =
                                    preferenceManager.getSharedPreferencesName();
                            preferenceManager.setSharedPreferencesName(
                                    RecommendedFlagsScreen.isFlagsScreen(fragmentName)
                                            ? Constants.REC_FLAGS
                                            : Constants.SHARED_PREF_NAME
                            );
                            try {
                                PreferenceScreen screen =
                                        preferenceManager.createPreferenceScreen(context);
                                new ScreenBuilder(context, screen, new PreferenceHelper(context))
                                        .buildFragmentForSearch(fragmentName, snapshot);
                                return screen;
                            } finally {
                                preferenceManager.setSharedPreferencesName(
                                        previousSharedPreferencesName
                                );
                            }
                        }
                    }
            );
        }

        public void onPause() {
            RecommendedFlags.removeChangeListener(recommendedFlagsChanged);
            refreshSearchIndexOnResume = rootFragment != null;
        }

        public void onResume() {
            if (rootSettings || RecommendedFlagsScreen.isFlagsScreen(fragmentName)) {
                RecommendedFlags.addChangeListener(recommendedFlagsChanged);
            }
            if (refreshSearchIndexOnResume) {
                refreshSearchIndexOnResume = false;
                refreshSearchIndex();
            }
        }

        private void refreshSearchIndex() {
            if (rootFragment != null && searchController == null) {
                rootFragment.refreshFlagsScreen();
                return;
            }
            if (rootFragment != null && searchController != null) {
                if (Constants.SPOOKD_FRAGMENT_REC_FLAGS.equals(fragmentName) && !searchController.state().searchMode) {
                    RecommendedFlags.Snapshot snapshot = RecommendedFlags.getSnapshot(false);
                    searchController.replaceIndex(rootFragment.indexFlags(snapshot.flags));
                    RecommendedFlagsScreen.updateCategories(activity, rootFragment.getPreferenceScreen(), false, snapshot);
                    return;
                }
                rootFragment.runPreservingScrollPosition(() -> {
                    searchController.replaceIndex(createSearchIndex(
                            rootFragment,
                            rootFragment.buildScreen(fragmentName)
                    ));
                });
            }
        }

        private void applySearchChromeState(boolean inToolbar) {
            if (inToolbar) {
                registerSearchBackCallback();
            } else {
                unregisterSearchBackCallback();
            }
            titleTextView.setVisibility(inToolbar ? View.GONE : View.VISIBLE);
            if (chromeOverlay != null && backButton != null) {
                chromeOverlay.bringChildToFront(backButton);
            }
        }

        public void onSaveInstanceState(Bundle outState) {
            SettingsSearchController.State searchState = searchController == null
                    ? null
                    : searchController.state();
            outState.putString(STATE_FRAGMENT_NAME, fragmentName);
            outState.putString(STATE_DISPLAY_TITLE, displayTitle);
            outState.putString(
                    STATE_SEARCH_QUERY,
                    searchState == null ? restoredSearchQuery : searchState.query
            );
            outState.putBoolean(
                    STATE_SEARCH_MODE,
                    searchState == null ? restoredSearchMode : searchState.searchMode
            );
            outState.putString(STATE_TARGET_PREFERENCE_KEY, targetPreferenceKey);

            // Instagram removes android:fragments during host creation, so keep our state under a Spookd key.
            android.app.Fragment fragment = activity.getFragmentManager()
                    .findFragmentById(FRAGMENT_CONTAINER_ID);
            if (fragment instanceof SettingsFragment) {
                outState.putParcelable(
                        STATE_FRAGMENT_STATE,
                        activity.getFragmentManager().saveFragmentInstanceState(fragment)
                );
            }
        }

        /** Leaves the search or offers a pending restart; false when Back should close the screen. */
        private boolean handleBack() {
            return exitSearchIfActive()
                    || (rootSettings && SettingsRestart.promptRestartIfPending(activity));
        }

        private boolean exitSearchIfActive() {
            if (searchController == null
                    || searchController.state() == null
                    || !searchController.state().searchMode) {
                return false;
            }
            searchController.exitSearchMode();
            return true;
        }

        private void registerSearchBackCallback() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || searchBackCallback != null) return;
            try {
                searchBackCallback = Api33BackHelper.register(activity, this::exitSearchIfActive);
            } catch (Throwable throwable) {
                Logger.printException(
                        () -> "Instagram settings search back callback registration failed",
                        throwable
                );
            }
        }

        private void unregisterSearchBackCallback() {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || searchBackCallback == null) return;
            try {
                Api33BackHelper.unregister(activity, searchBackCallback);
            } catch (Throwable throwable) {
                Logger.printException(
                        () -> "Instagram settings search back callback unregistration failed",
                        throwable
                );
            }
            searchBackCallback = null;
        }

        public void onDestroy() {
            RecommendedFlags.removeChangeListener(recommendedFlagsChanged);
            unregisterSearchBackCallback();
        }
    }

    private static final class PreferenceListContainer extends FrameLayout {
        private final int touchSlop;
        private boolean fromBackEdge;
        private float downX;
        private float downY;

        PreferenceListContainer(Context context) {
            super(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    WindowInsets insets = getRootWindowInsets();
                    fromBackEdge = false;
                    if (Build.VERSION.SDK_INT >= 29 && insets != null) {
                        android.graphics.Insets edges = insets.getSystemGestureInsets();
                        fromBackEdge = downX < edges.left || getWidth() - downX < edges.right;
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                case MotionEvent.ACTION_UP:
                    // ListView checks vertical movement only and can click a row after a back swipe.
                    float distanceX = Math.abs(event.getX() - downX);
                    if (fromBackEdge && distanceX > touchSlop && distanceX > Math.abs(event.getY() - downY)) {
                        return true;
                    }
                    break;
            }
            return super.onInterceptTouchEvent(event);
        }
    }

    public static class SettingsFragment extends PreferenceFragment {

        Context context;
        private PreferenceManager preferenceManager;
        private PreferenceHelper helper;
        private String fragmentName = Constants.SPOOKD_FRAGMENT_SETTINGS;
        private String targetPreferenceKey;
        private ListView listView;
        private View searchEntryView;
        private boolean searchEntryAdded;
        private final Map<String, Flag> searchableFlags = new HashMap<>();
        private final SharedPreferences.OnSharedPreferenceChangeListener dependencyListener =
                (preferences, key) -> {
                    helper.updateDependencies(getPreferenceScreen());
                    if (key == null || Settings.BROWSER_LISTS.key.equals(key) || AccountSettings.OWNER_KEY.equals(key)) {
                        BrowserLists.onRowDisplayed(findPreference("spookd_browser_lists"));
                    }
                    if (RecommendedFlagsScreen.isFlagsScreen(fragmentName) && listView != null) {
                        // Rebuild after the dialog has finished saving its preference value.
                        listView.removeCallbacks(this.refreshFlags);
                        listView.post(this.refreshFlags);
                    }
                };
        private final Runnable refreshFlags = () -> {
            Controller controller = getController(getActivity());
            if (controller == null || listView == null) return;
            if (RecommendedFlagsScreen.MODIFIED.equals(fragmentName)) {
                refreshFlagsScreen();
            } else if (Constants.SPOOKD_FRAGMENT_REC_FLAGS.equals(fragmentName)
                    && controller.searchController != null && !controller.searchController.state().searchMode) {
                RecommendedFlagsScreen.updateCategories(
                        context, getPreferenceScreen(), false, RecommendedFlags.getSnapshot(false));
            }
        };

        private void refreshFlagsScreen() {
            runPreservingScrollPosition(() -> setPreferenceScreen(buildScreen(fragmentName)));
        }

        private SettingsSearchIndex indexFlags(List<Flag> flags) {
            searchableFlags.clear();
            for (Flag flag : flags) {
                searchableFlags.put(flag.getCode().key, flag);
            }
            return SettingsSearchIndex.forRecommendedFlags(flags);
        }

        private void runPreservingScrollPosition(Runnable update) {
            ListView currentList = listView;
            android.os.Parcelable scrollState = currentList == null
                    ? null : currentList.onSaveInstanceState();
            update.run();
            if (scrollState != null) {
                // PreferenceFragment queues another bind when its screen changes.
                currentList.post(() -> {
                    if (listView == currentList) {
                        currentList.onRestoreInstanceState(scrollState);
                    }
                });
            }
        }

        void updateNavigationArguments(String fragmentName, String targetPreferenceKey) {
            this.fragmentName = fragmentName == null
                    ? Constants.SPOOKD_FRAGMENT_SETTINGS
                    : fragmentName;
            this.targetPreferenceKey = targetPreferenceKey;

            Bundle arguments = getArguments();
            if (arguments != null) {
                arguments.putString(Constants.SPOOKD_FRAGMENT_NAME, this.fragmentName);
                if (targetPreferenceKey == null || targetPreferenceKey.isEmpty()) {
                    arguments.remove(Constants.SPOOKD_SEARCH_TARGET_PREFERENCE_KEY);
                } else {
                    arguments.putString(
                            Constants.SPOOKD_SEARCH_TARGET_PREFERENCE_KEY,
                            targetPreferenceKey
                    );
                }
            }
        }

        @Override
        public void onResume() {
            super.onResume();
            preferenceManager.getSharedPreferences()
                    .registerOnSharedPreferenceChangeListener(dependencyListener);
            ReelsScrollLockDialogs.setResumed(findPreference(Settings.DISABLE_REELS_SCROLLING.key), true);
            helper.updateDependencies(getPreferenceScreen());
            BrowserLists.onRowDisplayed(findPreference("spookd_browser_lists"));
            Preference downloadPath = findPreference("spookd_download_set_path");
            if (downloadPath != null) downloadPath.setSummary(StorageUtils.getCustomPathForDisplay());
            Preference amoled = findPreference(Settings.AMOLED_THEME.key);
            if (amoled instanceof SwitchPref) ((SwitchPref) amoled).setChecked(MaterialYouTheme.isAmoledEnabled());
        }

        @Override
        public void onPause() {
            if (listView != null && getActivity().isFinishing()) {
                // A row click can already be queued when the closing animation starts.
                listView.setOnItemClickListener(null);
            }
            preferenceManager.getSharedPreferences()
                    .unregisterOnSharedPreferenceChangeListener(dependencyListener);
            ReelsScrollLockDialogs.setResumed(findPreference(Settings.DISABLE_REELS_SCROLLING.key), false);
            super.onPause();
        }

        @Override
        public void onDestroyView() {
            if (listView != null) listView.removeCallbacks(this.refreshFlags);
            listView = null;
            searchEntryView = null;
            searchEntryAdded = false;
            super.onDestroyView();
        }

        @Override
        public void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);

            context = getActivity();
            preferenceManager = getPreferenceManager();

            if (getArguments() != null) {
                fragmentName = getArguments().getString(
                        Constants.SPOOKD_FRAGMENT_NAME,
                        Constants.SPOOKD_FRAGMENT_SETTINGS
                );
                targetPreferenceKey = getArguments().getString(
                        Constants.SPOOKD_SEARCH_TARGET_PREFERENCE_KEY
                );
            }

            preferenceManager.setSharedPreferencesName(
                    RecommendedFlagsScreen.isFlagsScreen(fragmentName)
                            ? Constants.REC_FLAGS
                            : Constants.SHARED_PREF_NAME
            );

            setPreferenceScreen(buildScreen(fragmentName));
        }

        @Override
        public void onActivityCreated(Bundle savedInstanceState) {
            View rootView = getView();
            listView = null;
            if (rootView != null) {
                View list = rootView.findViewById(android.R.id.list);
                if (list instanceof ListView) {
                    listView = (ListView) list;
                }
            }
            if (listView != null) {
                int listPadding = InstagramPreferenceStyle.dp(context, SpookdType.SPACE_S);
                listView.setPadding(0, listPadding, 0, listPadding);
                listView.setClipToPadding(false);
                listView.setDivider(null);
                listView.setDividerHeight(0);
                listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
                listView.setCacheColorHint(Color.TRANSPARENT);
                listView.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
            }

            if (rootView != null) {
                rootView.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
            }

            Activity activity = getActivity();
            Controller controller = getController(activity);
            if ((isRootFragment() || RecommendedFlagsScreen.isFlagsScreen(fragmentName)) && controller != null) {
                controller.onRootFragmentReady(
                        this,
                        getPreferenceScreen()
                );
            }
            if (listView != null
                    && targetPreferenceKey != null
                    && !targetPreferenceKey.isEmpty()) {
                scrollToPreference(listView, targetPreferenceKey);
            }

            // Build the search screen before binding so a queued rebind cannot reset restored scroll state.
            super.onActivityCreated(savedInstanceState);
        }

        private PreferenceScreen buildScreen(String fragmentName) {
            PreferenceScreen screen = preferenceManager.createPreferenceScreen(context);
            helper = new PreferenceHelper(context);
            new ScreenBuilder(context, screen, helper).buildFragment(fragmentName);
            helper.updateDependencies(screen);
            return screen;
        }

        private boolean isRootFragment() {
            return fragmentName == null
                    || Constants.SPOOKD_FRAGMENT_SETTINGS.equals(fragmentName);
        }

        private void renderSearchState(SettingsSearchController.State state) {
            if ((!isRootFragment() && !RecommendedFlagsScreen.isFlagsScreen(fragmentName)) || state == null) {
                return;
            }

            PreferenceScreen screen = preferenceManager.createPreferenceScreen(context);
            if (!state.searchMode) {
                new ScreenBuilder(context, screen, new PreferenceHelper(context))
                        .buildFragment(fragmentName);
            } else if (RecommendedFlagsScreen.isFlagsScreen(fragmentName)) {
                for (SettingsSearchIndex.Result result : state.results) {
                    Flag flag = searchableFlags.get(result.preferenceKey);
                    if (flag != null) {
                        screen.addPreference(RecommendedFlagPreference.create(context, flag, true));
                    }
                }
            } else {
                for (SettingsSearchIndex.Result result : state.results) {
                    screen.addPreference(new SearchResultPreference(
                            context,
                            result
                    ));
                }
            }
            setPreferenceScreen(screen);
            if (listView != null) {
                if (Constants.SPOOKD_FRAGMENT_REC_FLAGS.equals(fragmentName)) {
                    listView.setTranscriptMode(state.searchMode
                            ? ListView.TRANSCRIPT_MODE_DISABLED : ListView.TRANSCRIPT_MODE_NORMAL);
                }
                if (searchEntryView != null) {
                    if (state.searchMode && searchEntryAdded) {
                        listView.removeHeaderView(searchEntryView);
                        searchEntryAdded = false;
                    } else if (!state.searchMode && !searchEntryAdded) {
                        listView.addHeaderView(searchEntryView, null, false);
                        searchEntryAdded = true;
                    }
                    listView.setPadding(0,
                            InstagramPreferenceStyle.dp(context, state.searchMode ? SpookdType.SPACE_S : 0),
                            0, InstagramPreferenceStyle.dp(context, SpookdType.SPACE_S));
                }
                screen.bind(listView);
            }
        }

        private void scrollToPreference(
                final ListView listView,
                final String preferenceKey
        ) {
            if (findPreference(preferenceKey) == null) {
                return;
            }

            listView.post(() -> {
                int position = findPreferencePosition(listView.getAdapter(), preferenceKey);
                if (position < 0) return;
                listView.setSelectionFromTop(position, InstagramPreferenceStyle.dp(context, 16));
            });
        }

        private static int findPreferencePosition(
                ListAdapter adapter,
                String preferenceKey
        ) {
            if (adapter == null) {
                return -1;
            }
            for (int position = 0; position < adapter.getCount(); position++) {
                Object item = adapter.getItem(position);
                if (item instanceof Preference && preferenceKey.equals(((Preference) item).getKey())) return position;
            }
            return -1;
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static class Api33BackHelper {
        static Object register(Activity activity, Runnable onBack) {
            OnBackInvokedCallback callback = onBack::run;
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
            return callback;
        }

        static void unregister(Activity activity, Object callback) {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) callback);
        }
    }
}

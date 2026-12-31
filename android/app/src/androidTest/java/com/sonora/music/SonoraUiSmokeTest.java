package com.sonora.music;

import android.Manifest;

import androidx.test.espresso.Espresso;
import androidx.test.espresso.action.ViewActions;
import androidx.test.espresso.assertion.ViewAssertions;
import androidx.test.espresso.matcher.ViewMatchers;
import androidx.test.ext.junit.rules.ActivityScenarioRule;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.rule.GrantPermissionRule;

import com.sonora.music.ui.auth.LoginActivity;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

@RunWith(AndroidJUnit4.class)
public class SonoraUiSmokeTest {

    @Rule
    public GrantPermissionRule notificationRule =
            GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS);

    @Rule
    public ActivityScenarioRule<LoginActivity> activityRule = new ActivityScenarioRule<>(LoginActivity.class);

    @Test
    public void loginScreenAndGuestBottomNavigationWork() {
        Espresso.onView(ViewMatchers.withId(R.id.btn_google_sign_in))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));
        Espresso.onView(ViewMatchers.withId(R.id.btn_guest_browse))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
                .perform(ViewActions.click());

        // Bottom navigation destinations should all be reachable
        Espresso.onView(ViewMatchers.withId(R.id.nav_search))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()))
                .perform(ViewActions.click());
        Espresso.onView(ViewMatchers.withId(R.id.et_search))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));

        Espresso.onView(ViewMatchers.withId(R.id.nav_library)).perform(ViewActions.click());
        Espresso.onView(ViewMatchers.withId(R.id.chip_lib_all))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));

        Espresso.onView(ViewMatchers.withId(R.id.nav_favorites)).perform(ViewActions.click());
        Espresso.onView(ViewMatchers.withId(R.id.btn_play_all))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));

        Espresso.onView(ViewMatchers.withId(R.id.nav_profile)).perform(ViewActions.click());
        Espresso.onView(ViewMatchers.withId(R.id.btn_open_settings))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));

        Espresso.onView(ViewMatchers.withId(R.id.nav_home)).perform(ViewActions.click());
        Espresso.onView(ViewMatchers.withId(R.id.tv_greeting))
                .check(ViewAssertions.matches(ViewMatchers.isDisplayed()));
    }
}

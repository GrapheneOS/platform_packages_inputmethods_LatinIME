/*
 * Copyright (C) 2026 GrapheneOS
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.inputmethod.latin;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.IBinder;
import android.os.Looper;
import android.test.ServiceTestCase;
import android.view.Display;
import android.view.SurfaceControlViewHost;
import android.view.View;
import android.view.Window;
import android.view.inputmethod.InputMethod;

import androidx.test.filters.SmallTest;

@SmallTest
public class HardwareKeyboardSuppressionTests
        extends ServiceTestCase<HardwareKeyboardSuppressionTests.TestLatinIME> {
    private static final int TEST_WIDTH = 1080;
    private static final int TEST_DECOR_HEIGHT = 2400;
    private static final int TEST_KEYBOARD_HEIGHT = 700;
    private static final int TEST_SUGGESTION_HEIGHT = 100;

    public static class TestLatinIME extends LatinIME {
        boolean mEvaluateInputViewShownOverride;

        @Override
        public boolean onEvaluateInputViewShown() {
            return mEvaluateInputViewShownOverride;
        }

        @Override
        public boolean isInputViewShown() {
            return false;
        }
    }

    private static final class AttachedDecorHost {
        private final SurfaceControlViewHost mHost;

        AttachedDecorHost(final Context context, final View decorView) {
            final Display display = context.getSystemService(DisplayManager.class)
                    .getDisplay(Display.DEFAULT_DISPLAY);
            mHost = new SurfaceControlViewHost(context, display, (IBinder) null);
            mHost.setView(decorView, TEST_WIDTH, TEST_DECOR_HEIGHT);
        }

        void release() {
            mHost.release();
        }
    }

    private TestLatinIME mLatinIME;
    private View mInputView;
    private Configuration mOriginalConfig;
    private AttachedDecorHost mAttachedDecorHost;

    public HardwareKeyboardSuppressionTests() {
        super(TestLatinIME.class);
    }

    @Override
    protected void setUp() throws Exception {
        super.setUp();
        if (Looper.myLooper() == null) {
            Looper.prepare();
        }
        setupService();
        mLatinIME = getService();
        mOriginalConfig = new Configuration(mLatinIME.getResources().getConfiguration());
        mLatinIME.onCreate();
        mInputView = mLatinIME.onCreateInputView();
        mLatinIME.setInputView(mInputView);
    }

    @Override
    protected void tearDown() throws Exception {
        if (mAttachedDecorHost != null) {
            mAttachedDecorHost.release();
            mAttachedDecorHost = null;
        }
        if (mLatinIME != null) {
            if (mOriginalConfig != null) {
                mLatinIME.getResources().updateConfiguration(
                        mOriginalConfig, mLatinIME.getResources().getDisplayMetrics());
                mLatinIME.loadSettings();
            }
            mLatinIME.mHandler.removeAllMessages();
            mLatinIME.onDestroy();
            mLatinIME = null;
        }
        super.tearDown();
    }

    private void attachDecorView() {
        if (mAttachedDecorHost == null) {
            mAttachedDecorHost = new AttachedDecorHost(
                    mLatinIME, mLatinIME.getWindow().getWindow().getDecorView());
        }
    }

    private void setHardwareKeyboardState(final boolean hasHardwareKeyboard,
            final boolean evaluateInputViewShown) {
        final Configuration conf = new Configuration(mLatinIME.getResources().getConfiguration());
        conf.orientation = Configuration.ORIENTATION_PORTRAIT;
        if (hasHardwareKeyboard) {
            conf.keyboard = Configuration.KEYBOARD_QWERTY;
            conf.hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_NO;
        } else {
            conf.keyboard = Configuration.KEYBOARD_NOKEYS;
            conf.hardKeyboardHidden = Configuration.HARDKEYBOARDHIDDEN_YES;
        }
        mLatinIME.getResources().updateConfiguration(
                conf, mLatinIME.getResources().getDisplayMetrics());
        mLatinIME.mEvaluateInputViewShownOverride = evaluateInputViewShown;
        mLatinIME.loadSettings();
    }

    private View prepareDecorAndInputArea(final int inputAreaVisibility,
            final int inputViewHeight) {
        final Window window = mLatinIME.getWindow().getWindow();
        final View decorView = window.getDecorView();
        decorView.setVisibility(View.VISIBLE);
        decorView.layout(0, 0, TEST_WIDTH, TEST_DECOR_HEIGHT);

        final View inputArea = window.findViewById(android.R.id.inputArea);
        inputArea.setVisibility(inputAreaVisibility);
        inputArea.layout(0, 0, TEST_WIDTH, inputViewHeight);
        mInputView.setVisibility(View.VISIBLE);
        mInputView.layout(0, 0, TEST_WIDTH, inputViewHeight);
        return inputArea;
    }

    private View prepareVisibleKeyboardAndSuggestionStrip() {
        attachDecorView();
        prepareDecorAndInputArea(View.VISIBLE, TEST_DECOR_HEIGHT);
        final View emojiPalettesView = mInputView.findViewById(R.id.emoji_palettes_view);
        if (emojiPalettesView != null) {
            emojiPalettesView.setVisibility(View.GONE);
        }
        final View mainKeyboardFrame = mInputView.findViewById(R.id.main_keyboard_frame);
        if (mainKeyboardFrame != null) {
            mainKeyboardFrame.setVisibility(View.VISIBLE);
        }
        final View visibleKeyboardView = mLatinIME.mKeyboardSwitcher.getVisibleKeyboardView();
        visibleKeyboardView.setVisibility(View.VISIBLE);
        visibleKeyboardView.layout(0, TEST_DECOR_HEIGHT - TEST_KEYBOARD_HEIGHT,
                TEST_WIDTH, TEST_DECOR_HEIGHT);
        final View suggestionStripView = mInputView.findViewById(R.id.suggestion_strip_view);
        suggestionStripView.setVisibility(View.VISIBLE);
        suggestionStripView.layout(
                0,
                TEST_DECOR_HEIGHT - TEST_KEYBOARD_HEIGHT - TEST_SUGGESTION_HEIGHT,
                TEST_WIDTH,
                TEST_DECOR_HEIGHT - TEST_KEYBOARD_HEIGHT);
        assertFalse("Expected main keyboard rather than emoji palettes",
                mLatinIME.mKeyboardSwitcher.isShowingEmojiPalettes());
        assertTrue("Expected visibleKeyboardView to be attached and shown",
                visibleKeyboardView.isShown());
        return visibleKeyboardView;
    }

    public void testOnShowInputRequested_returnsFalseWhenSuppressedByHardwareKeyboard() {
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                false /* evaluateInputViewShown */);

        assertFalse("Explicit show must be declined when suppressed by hardware keyboard",
                mLatinIME.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false));
        assertFalse("Implicit show must be declined when suppressed by hardware keyboard",
                mLatinIME.onShowInputRequested(0, false));
        assertFalse("Config-change re-show must be declined when suppressed by hardware keyboard",
                mLatinIME.onShowInputRequested(InputMethod.SHOW_EXPLICIT, true));
    }

    public void testOnShowInputRequested_returnsTrueWhenInputViewShownEvaluatesTrue() {
        setHardwareKeyboardState(false /* hasHardwareKeyboard */,
                true /* evaluateInputViewShown */);

        assertTrue("Explicit show must succeed when input view should be shown",
                mLatinIME.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false));
        assertTrue("Implicit show must succeed without hardware keyboard",
                mLatinIME.onShowInputRequested(0, false));
    }

    public void testOnShowInputRequested_returnsTrueWithHardwareKeyboardWhenSettingAllowsSoftIme() {
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                true /* evaluateInputViewShown */);

        assertTrue("Explicit show must succeed when onEvaluateInputViewShown returns true",
                mLatinIME.onShowInputRequested(InputMethod.SHOW_EXPLICIT, false));
    }

    public void testOnComputeInsets_goneInputAreaWithZeroHeightInputViewPreservesDecorHeight() {
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                false /* evaluateInputViewShown */);
        prepareDecorAndInputArea(View.GONE, 0);

        final InputMethodService.Insets outInsets = new InputMethodService.Insets();
        mLatinIME.onComputeInsets(outInsets);

        assertEquals(TEST_DECOR_HEIGHT, outInsets.contentTopInsets);
        assertEquals(TEST_DECOR_HEIGHT, outInsets.visibleTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_VISIBLE, outInsets.touchableInsets);
        assertTrue(outInsets.touchableRegion.isEmpty());
    }

    public void testOnComputeInsets_goneInputAreaWithStaleHeightInputViewPreservesDecorHeight() {
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                false /* evaluateInputViewShown */);
        prepareDecorAndInputArea(View.GONE, 900);

        final InputMethodService.Insets outInsets = new InputMethodService.Insets();
        mLatinIME.onComputeInsets(outInsets);

        assertEquals(TEST_DECOR_HEIGHT, outInsets.contentTopInsets);
        assertEquals(TEST_DECOR_HEIGHT, outInsets.visibleTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_VISIBLE, outInsets.touchableInsets);
        assertTrue(outInsets.touchableRegion.isEmpty());
    }

    public void testOnComputeInsets_suppressedHiddenKeyboardUsesDecorHeightNotStaleInputHeight() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        attachDecorView();
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                false /* evaluateInputViewShown */);
        prepareDecorAndInputArea(View.VISIBLE, 1200);
        final View emojiPalettesView = mInputView.findViewById(R.id.emoji_palettes_view);
        if (emojiPalettesView != null) {
            emojiPalettesView.setVisibility(View.GONE);
        }
        final View visibleKeyboardView = mLatinIME.mKeyboardSwitcher.getVisibleKeyboardView();
        visibleKeyboardView.setVisibility(View.GONE);
        assertFalse(mLatinIME.mKeyboardSwitcher.getVisibleKeyboardView().isShown());

        final InputMethodService.Insets outInsets = new InputMethodService.Insets();
        mLatinIME.onComputeInsets(outInsets);

        assertEquals(TEST_DECOR_HEIGHT, outInsets.contentTopInsets);
        assertEquals(TEST_DECOR_HEIGHT, outInsets.visibleTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION, outInsets.touchableInsets);
        assertTrue(outInsets.touchableRegion.isEmpty());
    }

    public void testOnComputeInsets_visibleKeyboardComputesExpectedTopInsetsAndTouchableRegion() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        setHardwareKeyboardState(false /* hasHardwareKeyboard */,
                true /* evaluateInputViewShown */);
        prepareVisibleKeyboardAndSuggestionStrip();

        final InputMethodService.Insets outInsets = new InputMethodService.Insets();
        mLatinIME.onComputeInsets(outInsets);

        final int expectedTop = TEST_DECOR_HEIGHT - TEST_KEYBOARD_HEIGHT - TEST_SUGGESTION_HEIGHT;
        assertEquals(expectedTop, outInsets.contentTopInsets);
        assertEquals(expectedTop, outInsets.visibleTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION, outInsets.touchableInsets);
        assertEquals(new Rect(0, expectedTop, TEST_WIDTH, TEST_DECOR_HEIGHT),
                outInsets.touchableRegion.getBounds());
    }

    public void testOnComputeInsets_shownKeyboardWithHardwareKeyboardComputesInsets() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return;
        }
        setHardwareKeyboardState(true /* hasHardwareKeyboard */,
                false /* evaluateInputViewShown */);
        prepareVisibleKeyboardAndSuggestionStrip();

        final InputMethodService.Insets outInsets = new InputMethodService.Insets();
        mLatinIME.onComputeInsets(outInsets);

        final int expectedTop = TEST_DECOR_HEIGHT - TEST_KEYBOARD_HEIGHT - TEST_SUGGESTION_HEIGHT;
        assertEquals(expectedTop, outInsets.contentTopInsets);
        assertEquals(expectedTop, outInsets.visibleTopInsets);
        assertEquals(InputMethodService.Insets.TOUCHABLE_INSETS_REGION, outInsets.touchableInsets);
        assertEquals(new Rect(0, expectedTop, TEST_WIDTH, TEST_DECOR_HEIGHT),
                outInsets.touchableRegion.getBounds());
    }
}

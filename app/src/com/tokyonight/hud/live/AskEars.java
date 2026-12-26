package com.tokyonight.hud.live;

import android.content.Intent;
import android.os.Bundle;
import android.os.RemoteException;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/**
 * Android makes the assistant's recogniser the phone's default one, for every app that asks for "the" recogniser. TN-HUD has none of
 * its own: this passes each request to Android's on-device recogniser and its answers back, so nothing is kept and no sound leaves the phone.
 */
public class AskEars extends RecognitionService {
    private SpeechRecognizer rec;

    @Override protected void onStartListening(Intent i, final Callback to) {
        end(); rec = Voice.recognizer(this);
        if (rec == null) { tell(to, SpeechRecognizer.ERROR_CLIENT); return; }
        rec.setRecognitionListener(new RecognitionListener() {
            public void onReadyForSpeech(Bundle b) { try { to.readyForSpeech(b); } catch (RemoteException e) { end(); } }
            public void onBeginningOfSpeech() { try { to.beginningOfSpeech(); } catch (RemoteException e) { end(); } }
            public void onRmsChanged(float v) { try { to.rmsChanged(v); } catch (RemoteException e) { end(); } }
            public void onBufferReceived(byte[] b) { try { to.bufferReceived(b); } catch (RemoteException e) { end(); } }
            public void onEndOfSpeech() { try { to.endOfSpeech(); } catch (RemoteException e) { end(); } }
            public void onEvent(int t, Bundle b) { }
            public void onPartialResults(Bundle b) { try { to.partialResults(b); } catch (RemoteException e) { end(); } }
            public void onResults(Bundle b) { try { to.results(b); } catch (RemoteException e) { Incidents.fail(AskEars.this, "speech for another app", e); } end(); }
            public void onError(int code) { tell(to, code); end(); }
        });
        rec.startListening(new Intent(i).setComponent(null).setPackage(null));
    }

    private void tell(Callback to, int code) { try { to.error(code); } catch (RemoteException e) { Incidents.fail(this, "speech for another app", e); } }
    private void end() { SpeechRecognizer r = rec; rec = null; if (r != null) r.destroy(); }
    @Override protected void onCancel(Callback to) { end(); }
    @Override protected void onStopListening(Callback to) { if (rec != null) rec.stopListening(); }
    @Override public void onDestroy() { end(); super.onDestroy(); }
}

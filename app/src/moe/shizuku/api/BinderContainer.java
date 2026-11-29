package moe.shizuku.api;

import android.os.IBinder;
import android.os.Parcel;
import android.os.Parcelable;

/**
 * The parcel Shizuku hands its binder over in (same class name and layout as Shizuku's own API library, so the
 * Bundle it sends can be read without that library).
 */
public class BinderContainer implements Parcelable {
    public IBinder binder;

    public BinderContainer(IBinder b) { binder = b; }

    protected BinderContainer(Parcel in) { binder = in.readStrongBinder(); }

    @Override public int describeContents() { return 0; }

    @Override public void writeToParcel(Parcel dest, int flags) { dest.writeStrongBinder(binder); }

    public static final Creator<BinderContainer> CREATOR = new Creator<BinderContainer>() {
        @Override public BinderContainer createFromParcel(Parcel in) { return new BinderContainer(in); }
        @Override public BinderContainer[] newArray(int size) { return new BinderContainer[size]; }
    };
}

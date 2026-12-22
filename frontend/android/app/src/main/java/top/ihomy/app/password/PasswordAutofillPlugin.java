package top.ihomy.app.password;

import android.app.Activity;
import android.os.CancellationSignal;

import androidx.credentials.CreateCredentialResponse;
import androidx.credentials.CreatePasswordRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.GetCredentialRequest;
import androidx.credentials.GetCredentialResponse;
import androidx.credentials.GetPasswordOption;
import androidx.credentials.PasswordCredential;
import androidx.credentials.exceptions.CreateCredentialCancellationException;
import androidx.credentials.exceptions.CreateCredentialException;
import androidx.credentials.exceptions.GetCredentialCancellationException;
import androidx.credentials.exceptions.GetCredentialException;
import androidx.credentials.exceptions.NoCredentialException;

import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

/**
 * 系统密码记录器接入(仅原生壳):登录页保存/读取账号密码。
 *
 * <p>使用 AndroidX Credential Manager(系统或 Google Play 服务提供的密码管理器),
 * App 内不另存一份登录密码。读取时由系统密码管理器做面容/指纹/锁屏校验后返回凭据。
 */
@CapacitorPlugin(name = "IhomyPasswordAutofill")
public class PasswordAutofillPlugin extends Plugin {

    private boolean getting;

    @PluginMethod
    public void available(PluginCall call) {
        boolean available;
        try {
            available = CredentialManager.create(getContext()) != null;
        } catch (Exception e) {
            available = false;
        }
        JSObject ret = new JSObject();
        ret.put("available", available);
        call.resolve(ret);
    }

    @PluginMethod
    public void getPassword(PluginCall call) {
        final Activity activity = getActivity();
        if (activity == null) {
            call.reject("no_activity", "UNAVAILABLE");
            return;
        }
        if (getting) {
            call.reject("busy", "BUSY");
            return;
        }
        final CredentialManager manager;
        try {
            manager = CredentialManager.create(activity);
        } catch (Exception e) {
            call.reject("unavailable", "UNAVAILABLE");
            return;
        }
        getting = true;
        GetCredentialRequest request = new GetCredentialRequest.Builder()
                .addCredentialOption(new GetPasswordOption())
                .build();
        manager.getCredentialAsync(activity, request, new CancellationSignal(), activity.getMainExecutor(),
                new CredentialManagerCallback<GetCredentialResponse, GetCredentialException>() {
                    @Override
                    public void onResult(GetCredentialResponse response) {
                        getting = false;
                        if (response.getCredential() instanceof PasswordCredential) {
                            PasswordCredential credential = (PasswordCredential) response.getCredential();
                            JSObject ret = new JSObject();
                            ret.put("username", credential.getId());
                            ret.put("password", credential.getPassword());
                            call.resolve(ret);
                        } else {
                            call.reject("no_credential", "NO_CREDENTIAL");
                        }
                    }

                    @Override
                    public void onError(GetCredentialException e) {
                        getting = false;
                        if (e instanceof GetCredentialCancellationException) {
                            call.reject("cancel", "USER_CANCELLED");
                        } else if (e instanceof NoCredentialException) {
                            call.reject("no_credential", "NO_CREDENTIAL");
                        } else {
                            call.reject(messageOf(e, "get_failed"), "GET_FAILED");
                        }
                    }
                });
    }

    @PluginMethod
    public void savePassword(PluginCall call) {
        final Activity activity = getActivity();
        if (activity == null) {
            call.reject("no_activity", "UNAVAILABLE");
            return;
        }
        String username = call.getString("username", "");
        String password = call.getString("password", "");
        if (username.isEmpty() || password.isEmpty()) {
            JSObject ret = new JSObject();
            ret.put("saved", false);
            call.resolve(ret);
            return;
        }
        final CredentialManager manager;
        try {
            manager = CredentialManager.create(activity);
        } catch (Exception e) {
            call.reject("unavailable", "UNAVAILABLE");
            return;
        }
        manager.createCredentialAsync(activity, new CreatePasswordRequest(username, password),
                new CancellationSignal(), activity.getMainExecutor(),
                new CredentialManagerCallback<CreateCredentialResponse, CreateCredentialException>() {
                    @Override
                    public void onResult(CreateCredentialResponse response) {
                        JSObject ret = new JSObject();
                        ret.put("saved", true);
                        call.resolve(ret);
                    }

                    @Override
                    public void onError(CreateCredentialException e) {
                        if (e instanceof CreateCredentialCancellationException) {
                            call.reject("cancel", "USER_CANCELLED");
                        } else {
                            call.reject(messageOf(e, "save_failed"), "SAVE_FAILED");
                        }
                    }
                });
    }

    private static String messageOf(Exception e, String fallback) {
        String message = e.getMessage();
        return message == null || message.trim().isEmpty() ? fallback : message;
    }
}

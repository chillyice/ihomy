namespace IhomySigner
{
    public sealed class FoundDevice
    {
        public string Udid, Name;
        public bool Usb;
    }

    public sealed class SignResult
    {
        public bool Success, NeedsAction, AccountBlocked;
        public string Message;
    }
}

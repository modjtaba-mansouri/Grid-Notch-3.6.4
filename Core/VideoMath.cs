using System.Text.RegularExpressions;

namespace EasyNotch.Core;

public static class VideoMath
{
    /// <summary>The video id from a YouTube link, or null if it isn't one.</summary>
    public static string? YouTubeId(string link)
    {
        if (!Uri.TryCreate(link.Trim(), UriKind.Absolute, out var u) || u.Scheme is not ("http" or "https")) return null;
        string host = u.Host.ToLowerInvariant();
        if (host.StartsWith("www.")) host = host[4..];
        if (host.StartsWith("m.")) host = host[2..];
        string? id = null;
        if (host == "youtu.be") id = u.AbsolutePath.Trim('/');
        else if (host is "youtube.com" or "music.youtube.com" or "youtube-nocookie.com")
        {
            var path = Regex.Match(u.AbsolutePath, "^/(?:shorts|embed|live)/([^/]+)");
            var query = Regex.Match(u.Query, "[?&]v=([^&]+)");
            id = path.Success ? path.Groups[1].Value : query.Success ? query.Groups[1].Value : null;
        }
        return id is not null && Regex.IsMatch(id, "^[A-Za-z0-9_-]{11}$") ? id : null;
    }

    /// <summary>Largest rectangle with the source's shape that fits the box, centred.</summary>
    public static (int X, int Y, int W, int H) Fit(int srcW, int srcH, int boxW, int boxH)
    {
        if (srcW <= 0 || srcH <= 0 || boxW <= 0 || boxH <= 0) return (0, 0, 0, 0);
        double scale = Math.Min(boxW / (double)srcW, boxH / (double)srcH);
        int w = (int)Math.Round(srcW * scale), h = (int)Math.Round(srcH * scale);
        return ((boxW - w) / 2, (boxH - h) / 2, w, h);
    }
}

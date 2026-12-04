using System.ComponentModel.DataAnnotations;
using Jellyfin.Database.Implementations.Enums;
using MediaBrowser.Controller.Library;
using MediaBrowser.Controller.Session;
using Microsoft.AspNetCore.Authorization;
using Microsoft.AspNetCore.Http;
using Microsoft.AspNetCore.Mvc;
using Microsoft.Extensions.Logging;

namespace Jellyfin.Plugin.NflixAuth;

/// <summary>Body of a Mira Connect sign-in request.</summary>
public sealed class MiraLoginRequest
{
    /// <summary>Gets or sets the OIDC ID token issued by Authentik.</summary>
    [Required] public string IdToken { get; set; } = string.Empty;

    /// <summary>Gets or sets the device id.</summary>
    [Required] public string DeviceId { get; set; } = string.Empty;

    /// <summary>Gets or sets the device name.</summary>
    [Required] public string DeviceName { get; set; } = string.Empty;

    /// <summary>Gets or sets the client application name.</summary>
    [Required] public string App { get; set; } = string.Empty;

    /// <summary>Gets or sets the client application version.</summary>
    [Required] public string AppVersion { get; set; } = string.Empty;
}

/// <summary>Mira Connect sign-in endpoints.</summary>
[ApiController]
[Route("NflixAuth")]
public sealed class NflixAuthController : ControllerBase
{
    private readonly ISessionManager _sessionManager;
    private readonly IUserManager _userManager;
    private readonly IHttpClientFactory _httpClientFactory;
    private readonly OidcValidator _validator;
    private readonly ILogger<NflixAuthController> _logger;

    /// <summary>Initializes a new instance of the <see cref="NflixAuthController"/> class.</summary>
    public NflixAuthController(ISessionManager sessionManager, IUserManager userManager, IHttpClientFactory httpClientFactory, ILogger<NflixAuthController> logger)
    {
        _sessionManager = sessionManager;
        _userManager = userManager;
        _validator = new OidcValidator(httpClientFactory);
        _httpClientFactory = httpClientFactory;
        _logger = logger;
    }

    private static PluginConfiguration Config => Plugin.Instance?.Configuration ?? new PluginConfiguration();

    /// <summary>Profile pictures collected from Mira Connect, for the web interface (same photo as the app).</summary>
    [HttpGet("Avatars")]
    [Authorize]
    public async Task<IActionResult> GetAvatars()
    {
        var sync = MiraDirectory.EnsureFresh(_userManager, _httpClientFactory, _logger);
        if (!MiraDirectory.Ready) await Task.WhenAny(sync, Task.Delay(TimeSpan.FromSeconds(15))).ConfigureAwait(false);
        // Pictures received at sign-in, overridden by the Mira directory (always the latest picture).
        var all = new Dictionary<string, string>(MiraAvatars.All(), StringComparer.OrdinalIgnoreCase);
        foreach (var (id, url) in MiraDirectory.Urls()) all[id] = url;
        return Ok(all);
    }

    /// <summary>Mira profile picture of one account (anonymous, like Jellyfin user pictures).</summary>
    [HttpGet("Avatars/{id}/Image")]
    [AllowAnonymous]
    public IActionResult GetAvatarImage([FromRoute] string id)
    {
        if (MiraDirectory.Image(id.ToLowerInvariant()) is not { } image) return NotFound();
        Response.Headers.CacheControl = "public, max-age=604800, immutable";
        return PhysicalFile(image.Path, image.ContentType);
    }

    /// <summary>Public client configuration consumed by the Android app.</summary>
    [HttpGet("Config")]
    [AllowAnonymous]
    public IActionResult GetConfig() => Ok(new { Config.Issuer, Config.ClientId, Version = "1.4.1" });

    /// <summary>Exchanges a Mira Connect ID token for a Jellyfin session.</summary>
    [HttpPost("Mira")]
    [AllowAnonymous]
    [ProducesResponseType(StatusCodes.Status200OK)]
    public async Task<IActionResult> Mira([FromBody] MiraLoginRequest request, CancellationToken cancellationToken)
    {
        var remote = HttpContext.Connection.RemoteIpAddress?.ToString() ?? string.Empty;
        MiraIdentity identity;
        try
        {
            identity = await _validator.ValidateAsync(request.IdToken, Config, cancellationToken).ConfigureAwait(false);
        }
        catch (Exception e) when (e is UnauthorizedAccessException or FormatException or System.Text.Json.JsonException or KeyNotFoundException or InvalidOperationException)
        {
            _logger.LogWarning("Nflix Auth: rejected Mira token from {Remote}: {Message}", remote, e.Message);
            return Unauthorized(new { Message = e is UnauthorizedAccessException ? e.Message : "Jeton Mira invalide." });
        }
        catch (HttpRequestException e)
        {
            _logger.LogError(e, "Nflix Auth: unable to reach the Mira issuer");
            return StatusCode(StatusCodes.Status502BadGateway, new { Message = "Mira Connect est injoignable. Réessayez." });
        }

        if (Config.RequiredGroup.Length > 0 && !identity.Groups.Contains(Config.RequiredGroup, StringComparer.OrdinalIgnoreCase))
        {
            _logger.LogWarning("Nflix Auth: {User} lacks group {Group}", identity.Username, Config.RequiredGroup);
            return StatusCode(StatusCodes.Status403Forbidden, new { Message = "Votre abonnement Mira ne donne pas accès à Nflix." });
        }

        // Nflix Family 1.6 profiles without account ("nfp." users) never open through Mira sign-in.
        if (identity.Username.StartsWith("nfp.", StringComparison.OrdinalIgnoreCase))
        {
            return StatusCode(StatusCodes.Status403Forbidden, new { Message = "Ce nom est réservé aux profils Nflix." });
        }

        var user = _userManager.GetUserByName(identity.Username);
        if (user is null)
        {
            return NotFound(new { Message = "Compte Nflix pas encore activé. Connectez-vous une première fois avec votre identifiant et mot de passe Mira." });
        }

        if (user.Permissions.Any(p => p.Kind == PermissionKind.IsDisabled && p.Value))
        {
            return StatusCode(StatusCodes.Status403Forbidden, new { Message = "Ce compte Nflix est désactivé." });
        }

        try
        {
            var result = await _sessionManager.AuthenticateDirect(new AuthenticationRequest
            {
                UserId = user.Id,
                Username = user.Username,
                App = request.App,
                AppVersion = request.AppVersion,
                DeviceId = request.DeviceId,
                DeviceName = request.DeviceName,
                RemoteEndPoint = remote
            }).ConfigureAwait(false);
            if (!string.IsNullOrEmpty(identity.Avatar)) MiraAvatars.Save(user.Id.ToString("N"), identity.Avatar);
            _logger.LogInformation("Nflix Auth: {User} signed in with Mira Connect on {Device}", user.Username, request.DeviceName);
            return Ok(result);
        }
        catch (System.Security.SecurityException e)
        {
            return StatusCode(StatusCodes.Status403Forbidden, new { e.Message });
        }
    }
}

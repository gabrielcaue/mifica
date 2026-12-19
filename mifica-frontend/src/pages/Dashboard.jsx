import { ethers } from 'ethers';
import { useAuth } from '../context/AuthContext';
import { useNavigate } from 'react-router-dom';
import { useEffect, useState } from 'react';
import api from '../services/api';

// Componentes
import Topo from '../components/Topo';
import TransacoesList from '../components/TransacoesList';

const formatarReal = (valor) => {
  if (valor === null || valor === undefined || isNaN(valor)) return 'R$ 0';

  const valorInteiro = Math.floor(valor);
  const valorFormatado = valorInteiro.toLocaleString('pt-BR');

  return `R$ ${valorFormatado}`;
};

const formatarEndereco = (endereco) => {
  if (!endereco) return '—';
  return `${endereco.slice(0, 6)}...${endereco.slice(-4)}`;
};

const formatarSaldoMatic = (saldo) => {
  if (!saldo) return '0.00';

  try {
    const valor = Number(ethers.formatEther(saldo));
    return valor.toLocaleString('pt-BR', {
      minimumFractionDigits: 2,
      maximumFractionDigits: 4,
    });
  } catch (error) {
    return '0.00';
  }
};

const calcularEntradaSaidaDoUsuario = (lista, emailUsuario) => {
  if (!emailUsuario) return { entrada: 0, saida: 0, total: 0 };

  const emailNormalizado = String(emailUsuario).toLowerCase();

  const entrada = lista.reduce((acc, tx) => {
    const destinatario = String(tx?.destinatario || '').toLowerCase();
    const valorTx = Number(tx?.valor || 0);
    return destinatario === emailNormalizado ? acc + valorTx : acc;
  }, 0);

  const saida = lista.reduce((acc, tx) => {
    const remetente = String(tx?.remetente || '').toLowerCase();
    const valorTx = Number(tx?.valor || 0);
    return remetente === emailNormalizado ? acc + valorTx : acc;
  }, 0);

  return {
    entrada,
    saida,
    total: entrada + saida,
  };
};

export default function Dashboard() {
  const { usuario } = useAuth();
  const navigate = useNavigate();

  const [transacoes, setTransacoes] = useState([]);
  const [saldoDisponivel, setSaldoDisponivel] = useState(0);
  const [totalMovimentado, setTotalMovimentado] = useState(0);
  const [ultimaTransacao, setUltimaTransacao] = useState(null);
  const [destinatario, setDestinatario] = useState('');
  const [valor, setValor] = useState('');
  const [refreshTransacoes, setRefreshTransacoes] = useState(0);
  const [erroTransacao, setErroTransacao] = useState('');
  const [sucessoTransacao, setSucessoTransacao] = useState('');
  const [walletModalOpen, setWalletModalOpen] = useState(false);
  const [walletConnected, setWalletConnected] = useState(false);
  const [walletAddress, setWalletAddress] = useState('');
  const [linkedWalletAddresses, setLinkedWalletAddresses] = useState([]);
  const [walletAddressToUse, setWalletAddressToUse] = useState('');
  const [walletBalance, setWalletBalance] = useState('0.00');
  const [walletNetwork, setWalletNetwork] = useState('Polygon');
  const [walletError, setWalletError] = useState('');
  const [isConnectingWallet, setIsConnectingWallet] = useState(false);

  useEffect(() => {
    api.get('/blockchain/transacoes')
      .then((response) => {
        const lista = response.data;
        setTransacoes(lista);

        const { entrada, saida } = calcularEntradaSaidaDoUsuario(lista, usuario?.email);
        const ehAdmin = usuario?.role === 'ROLE_ADMIN';

        if (ehAdmin) {
          setSaldoDisponivel(Math.max(0, 1_000_000 - saida));
        } else {
          setSaldoDisponivel(Math.max(0, entrada - saida));
        }

        setTotalMovimentado(saida);

        if (lista.length > 0) {
          setUltimaTransacao(lista[lista.length - 1]);
        }
      })
      .catch((error) => console.error('Erro ao buscar transações:', error));
  }, [usuario?.email]);

  const connectWallet = async () => {
    setWalletError('');

    if (!window.ethereum) {
      setWalletError('MetaMask não encontrada. Instale a extensão para continuar.');
      return;
    }

    setIsConnectingWallet(true);

    try {
      const provider = new ethers.BrowserProvider(window.ethereum);
      const accounts = await provider.send('eth_requestAccounts', []);

      if (!accounts || !accounts.length) {
        throw new Error('Nenhuma conta foi selecionada na MetaMask.');
      }

      const account = walletAddressToUse
        ? accounts.find((address) => address.toLowerCase() === walletAddressToUse.toLowerCase())
        : accounts[0];

      if (!account) {
        throw new Error(`Selecione na MetaMask a carteira ${formatarEndereco(walletAddressToUse)} e tente novamente.`);
      }

      const jaVinculada = linkedWalletAddresses.some((address) => address.toLowerCase() === account.toLowerCase());
      if (!jaVinculada) {
        const { data: desafio } = await api.post('/usuarios/perfil/carteira/desafio', { address: account });
        const signer = await provider.getSigner(account);
        const signature = await signer.signMessage(desafio.message);
        const { data: vinculo } = await api.post('/usuarios/perfil/carteira', {
          address: account,
          signature,
        });
        setLinkedWalletAddresses((enderecosAtuais) =>
          enderecosAtuais.some((address) => address.toLowerCase() === vinculo.walletAddress.toLowerCase())
            ? enderecosAtuais
            : [...enderecosAtuais, vinculo.walletAddress]
        );
      }

      const network = await provider.getNetwork();
      const balance = await provider.getBalance(account);
      const chainId = Number(network.chainId);

      setWalletAddress(account);
      setWalletBalance(formatarSaldoMatic(balance));
      setWalletNetwork(chainId === 137 ? 'Polygon' : `Rede ${chainId}`);
      setWalletConnected(true);
      setWalletError('');
      setWalletModalOpen(false);
      setWalletAddressToUse('');

      if (chainId !== 137) {
        setWalletError('Carteira vinculada. A rede atual não é Polygon; troque a rede na MetaMask e conecte novamente para atualizar o saldo.');
      }
    } catch (error) {
      console.error('Erro ao conectar carteira:', error);
      setWalletError(error?.response?.data || error?.message || 'Não foi possível conectar com a MetaMask.');
      setWalletConnected(false);
      setWalletAddress('');
      setWalletBalance('0.00');
    } finally {
      setIsConnectingWallet(false);
    }
  };

  const openWalletConnection = (address = '') => {
    setWalletAddressToUse(address);
    setWalletError('');
    setWalletModalOpen(true);
  };

  const disconnectWalletSession = () => {
    setWalletConnected(false);
    setWalletAddress('');
    setWalletBalance('0.00');
    setWalletNetwork('Polygon');
    setWalletError('Carteira desconectada desta sessão. O vínculo com sua conta Mifica foi mantido.');
  };

  useEffect(() => {
    setWalletConnected(false);
    setWalletAddress('');
    setWalletBalance('0.00');
    setWalletError('');
    setLinkedWalletAddresses([]);

    if (!usuario?.email) return undefined;

    let active = true;
    api.get('/usuarios/perfil/carteira')
      .then(({ data }) => {
        if (active) setLinkedWalletAddresses(data.walletAddresses || []);
      })
      .catch((error) => {
        console.error('Erro ao consultar carteira vinculada:', error);
      });

    return () => {
      active = false;
    };
  }, [usuario?.email]);

  useEffect(() => {
    if (!window.ethereum?.on) return undefined;

    const resetManualConnection = () => {
      setWalletConnected(false);
      setWalletAddress('');
      setWalletBalance('0.00');
      setWalletError('A carteira ou rede mudou. Clique em conectar para autorizar novamente.');
    };

    window.ethereum.on('accountsChanged', resetManualConnection);
    window.ethereum.on('chainChanged', resetManualConnection);

    return () => {
      window.ethereum.removeListener('accountsChanged', resetManualConnection);
      window.ethereum.removeListener('chainChanged', resetManualConnection);
    };
  }, []);

  const handleRegistrarTransacao = async (e) => {
    e.preventDefault();
    setErroTransacao('');
    setSucessoTransacao('');

    if (!destinatario || !valor) {
      setErroTransacao('Informe destinatário e valor.');
      return;
    }

    try {
      await api.post('/transacoes', {
        destinatario,
        valor: Number(valor),
      });

      setSucessoTransacao('Transação registrada com sucesso!');
      setDestinatario('');
      setValor('');
      setRefreshTransacoes((prev) => prev + 1);

      const response = await api.get('/blockchain/transacoes');
      const lista = response.data;
      setTransacoes(lista);

      const { entrada, saida } = calcularEntradaSaidaDoUsuario(lista, usuario?.email);
      const ehAdmin = usuario?.role === 'ROLE_ADMIN';

      if (ehAdmin) {
        setSaldoDisponivel(Math.max(0, 1_000_000 - saida));
      } else {
        setSaldoDisponivel(Math.max(0, entrada - saida));
      }

      setTotalMovimentado(saida);
      if (lista.length > 0) {
        setUltimaTransacao(lista[lista.length - 1]);
      }

      setTimeout(() => setSucessoTransacao(''), 3000);
    } catch (error) {
      console.error('Erro ao registrar transação:', error);
      const mensagemErro = error?.response?.data || 'Não foi possível registrar a transação.';
      if (typeof mensagemErro === 'string' && (mensagemErro.toLowerCase().includes('destinatário') || mensagemErro.toLowerCase().includes('não encontrado') || mensagemErro.toLowerCase().includes('nao encontrado'))) {
        setErroTransacao('Destinatário não encontrado.');
      } else {
        setErroTransacao(typeof mensagemErro === 'string' ? mensagemErro : 'Não foi possível registrar a transação.');
      }
    }
  };

  if (!usuario) {
    return (
      <div className="min-h-screen flex items-center justify-center bg-gradient-to-br from-gray-900 via-gray-800 to-gray-900 text-white">
        <p className="text-xl">Você precisa estar logado para acessar o dashboard.</p>
      </div>
    );
  }

  return (
    <div className="min-h-screen bg-gradient-to-br from-gray-900 via-gray-800 to-gray-900 text-white">
      <Topo />

      {walletModalOpen && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 px-4">
          <div className="w-full max-w-md rounded-2xl border border-blue-500/50 bg-slate-900 p-6 shadow-2xl">
            <div className="flex items-center justify-between mb-4">
              <h3 className="text-2xl font-semibold text-blue-300">Conectar carteira</h3>
              <button
                type="button"
                onClick={() => setWalletModalOpen(false)}
                className="text-gray-400 hover:text-white"
              >
                ✕
              </button>
            </div>

            <div className="space-y-4">
              <p className="text-sm text-gray-300">
                A conexão só começa quando você clica abaixo. A carteira ficará vinculada apenas a esta conta Mifica.
              </p>

              <div className="rounded-xl border border-dashed border-blue-500/60 bg-blue-500/5 p-4 text-sm text-blue-100">
                <p className="font-semibold mb-2">Informações importantes</p>
                <ul className="space-y-1 text-xs text-blue-100/90">
                  <li>• A primeira vinculação pede uma assinatura de confirmação, sem gas.</li>
                  <li>• Conectar e consultar saldo não cobra gas; transações podem cobrar.</li>
                  <li>• A rede ideal para este app é Polygon.</li>
                </ul>
              </div>

              <button
                type="button"
                onClick={connectWallet}
                disabled={isConnectingWallet}
                className="w-full rounded-lg bg-blue-600 px-4 py-3 font-semibold text-white transition hover:bg-blue-500 disabled:cursor-not-allowed disabled:opacity-60"
              >
                {isConnectingWallet ? 'Conectando...' : 'Continuar com MetaMask'}
              </button>
            </div>
          </div>
        </div>
      )}

      <div className="max-w-6xl mx-auto px-4 md:px-6 py-6 md:py-10">
        <h1 className="text-2xl md:text-4xl font-bold text-blue-400 mb-2">Bem-vindo ao Mifica</h1>
        <p className="text-sm md:text-lg text-gray-300 mb-6 md:mb-8">Construa sua reputação digital</p>

        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
          <div className="bg-white/10 backdrop-blur-md rounded-xl p-4 md:p-6 shadow-lg border border-blue-500">
            <h2 className="text-xl md:text-2xl font-semibold text-blue-300 mb-4">Perfil do Usuário</h2>
            <p><strong>Nome:</strong> {usuario.nome}</p>
            <p><strong>Email:</strong> {usuario.email}</p>
            <p><strong>Reputação:</strong> {usuario.reputacao}</p>

            <div className="mt-4">
              <p className="font-semibold mb-2">Conquistas:</p>
              <ul className="list-disc ml-6 text-xs md:text-sm">
                {usuario.conquistas?.length > 0 ? (
                  usuario.conquistas.map((c, i) => <li key={i}>{c}</li>)
                ) : (
                  <li>Nenhuma conquista registrada</li>
                )}
              </ul>
            </div>

            {usuario.role === 'ROLE_ADMIN' && (
              <button
                onClick={() => {
                  sessionStorage.setItem('adminPanelAccess', 'true');
                  navigate('/admin');
                }}
                className="bg-green-600 text-white px-4 py-2 rounded hover:bg-green-700 transition mt-6"
              >
                Acessar Área Administrativa
              </button>
            )}
          </div>

          <div className="bg-white/10 backdrop-blur-md rounded-xl p-4 md:p-6 shadow-lg border border-indigo-500">
            <div className="flex items-center justify-between gap-3 mb-4">
              <h2 className="text-xl md:text-2xl font-semibold text-indigo-300">Carteira e saldo</h2>
              <span
                className={`rounded-full px-2 py-1 text-xs font-medium ${
                  walletConnected ? 'bg-green-500/20 text-green-300' : 'bg-gray-500/20 text-gray-300'
                }`}
              >
                {walletConnected ? 'Conectada nesta sessão' : linkedWalletAddress ? 'Vinculada · desconectada' : 'Não vinculada'}
              </span>
            </div>

            {!walletConnected ? (
              <div className="space-y-4">
                <div className="rounded-xl border border-dashed border-indigo-500/60 bg-indigo-500/5 p-4">
                  <p className="text-sm text-gray-300">
                    {linkedWalletAddresses.length
                      ? `${linkedWalletAddresses.length} carteira(s) vinculada(s). Escolha uma para conectar ou adicione outra carteira MetaMask.`
                      : 'Vincule uma carteira MetaMask a esta conta. Você precisará clicar para autorizar a conexão; ela não será iniciada automaticamente.'}
                  </p>
                  <button
                    type="button"
                    onClick={() => openWalletConnection()}
                    className="mt-4 w-full rounded-lg bg-indigo-600 px-4 py-3 font-semibold text-white transition hover:bg-indigo-500"
                  >
                    {linkedWalletAddresses.length ? 'Conectar / adicionar carteira' : 'Vincular MetaMask'}
                  </button>
                  {linkedWalletAddresses.map((address) => (
                    <button
                      key={address.toLowerCase()}
                      type="button"
                      onClick={() => openWalletConnection(address)}
                      className="mt-2 w-full rounded-lg border border-indigo-400/40 px-4 py-2 text-sm text-indigo-100 hover:bg-indigo-500/10"
                    >
                      Usar carteira {formatarEndereco(address)}
                    </button>
                  ))}
                </div>

                <div className="grid grid-cols-1 gap-2 text-sm">
                  <p><strong>Valor total:</strong> {formatarReal(saldoDisponivel)}</p>
                  <p><strong>Total movimentado:</strong> {formatarReal(totalMovimentado)}</p>
                  <p><strong>Gas:</strong> conectar ou vincular não cobra; transações podem cobrar.</p>
                </div>
                <button
                  type="button"
                  onClick={() => openWalletConnection()}
                  className="w-full rounded-lg border border-indigo-400/40 px-4 py-2 text-sm font-semibold text-indigo-100 hover:bg-indigo-500/10"
                >
                  Adicionar outra carteira MetaMask
                </button>
              </div>
            ) : (
              <div className="space-y-4">
                <div className="rounded-2xl border border-emerald-500/50 bg-emerald-500/5 p-4">
                  <div className="flex items-center justify-between text-xs text-emerald-200">
                    <span>Carteira</span>
                    <span>{walletNetwork}</span>
                  </div>
                  <p className="mt-2 text-xl font-semibold text-white">{formatarEndereco(walletAddress)}</p>
                  <p className="mt-3 text-3xl font-bold text-emerald-300">{walletBalance} {walletNetwork === 'Polygon' ? 'POL' : 'ativo nativo'}</p>
                </div>

                <div className="grid grid-cols-1 gap-2 text-sm">
                  <p><strong>Valor total:</strong> {formatarReal(saldoDisponivel)}</p>
                  <p><strong>Total movimentado:</strong> {formatarReal(totalMovimentado)}</p>
                  <p><strong>Saldo da carteira:</strong> {walletBalance} {walletNetwork === 'Polygon' ? 'POL' : 'ativo nativo'}</p>
                  <p><strong>Rede:</strong> {walletNetwork}</p>
                </div>

                <div className="space-y-2">
                  <p className="text-sm font-semibold text-gray-200">Minhas carteiras</p>
                  {linkedWalletAddresses.map((address) => (
                    <button
                      key={address.toLowerCase()}
                      type="button"
                      onClick={() => openWalletConnection(address)}
                      className={`w-full rounded-lg border px-3 py-2 text-left text-sm ${
                        walletAddress.toLowerCase() === address.toLowerCase()
                          ? 'border-emerald-400 bg-emerald-500/10 text-emerald-100'
                          : 'border-white/10 text-gray-300 hover:bg-white/5'
                      }`}
                    >
                      {formatarEndereco(address)}{walletAddress.toLowerCase() === address.toLowerCase() ? ' · conectada' : ''}
                    </button>
                  ))}
                </div>

                <button
                  type="button"
                  onClick={disconnectWalletSession}
                  className="w-full rounded-lg border border-emerald-500/60 bg-emerald-500/10 px-4 py-2 text-sm font-semibold text-emerald-200 hover:bg-emerald-500/20"
                >
                  Desconectar desta sessão
                </button>
              </div>
            )}

            {walletError && (
              <div className="mt-4 rounded-lg border border-amber-500/60 bg-amber-500/10 p-3 text-sm text-amber-200">
                {walletError}
              </div>
            )}

            {ultimaTransacao && (
              <p className="mt-4 text-sm text-gray-300">
                <strong>Última transação:</strong> {ultimaTransacao.destinatario} | {formatarReal(ultimaTransacao.valor)}
              </p>
            )}
          </div>
        </div>

        {usuario.role === 'ROLE_ADMIN' && (
          <div className="bg-white/10 backdrop-blur-md rounded-xl p-4 md:p-6 shadow-lg border border-gray-500 mt-8 md:mt-10">
            <h2 className="text-xl md:text-2xl font-semibold text-gray-300 mb-4">Transações Blockchain</h2>

            <form onSubmit={handleRegistrarTransacao} className="space-y-4 mb-6">
              <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
                <input
                  type="text"
                  placeholder="Destinatário"
                  value={destinatario}
                  onChange={(e) => setDestinatario(e.target.value)}
                  className="bg-white text-gray-800 px-4 py-2 rounded-md border border-gray-300 focus:outline-none focus:ring-2 focus:ring-blue-500"
                />
                <input
                  type="number"
                  placeholder="Valor"
                  value={valor}
                  onChange={(e) => setValor(e.target.value)}
                  className="bg-white text-gray-800 px-4 py-2 rounded-md border border-gray-300 focus:outline-none focus:ring-2 focus:ring-blue-500"
                />
              </div>

              {erroTransacao && (
                <div className="p-3 md:p-4 bg-red-900/30 border border-red-500 rounded-md">
                  <p className="text-red-400 text-sm md:text-base font-semibold">⚠️ {erroTransacao}</p>
                </div>
              )}

              {sucessoTransacao && (
                <div className="p-3 md:p-4 bg-green-900/30 border border-green-500 rounded-md">
                  <p className="text-green-400 text-sm md:text-base font-semibold">✓ {sucessoTransacao}</p>
                </div>
              )}

              <div>
                <button
                  type="submit"
                  className="w-full md:w-auto px-6 py-2 border border-blue-500 text-blue-500 rounded-md font-semibold hover:bg-blue-500 hover:text-white transition"
                >
                  Registrar
                </button>
              </div>
            </form>

            <div className="mt-8">
              <TransacoesList refreshKey={refreshTransacoes} />
            </div>
          </div>
        )}
      </div>
    </div>
  );
}
